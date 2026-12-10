import { writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { isDeepStrictEqual } from 'node:util'
import { fixtureJson } from './fixture-json.mjs'
import { NUDGE_TICKS, PRE_SETTLE_TICKS, SETTLE_TICKS, lookupScenario, proofAsserts, pythonRegex, realClientReasons, runScenario, withLearnLevel } from './ledger-beats.mjs'
import { playerName } from './ledger-qa.mjs'
import { botItemState } from './ledger-item-actions.mjs'

// Death-save deadlines are persisted player data that neither qa reset nor proof cooldowns clears.
const DEATH_SAVE_SLOTS = ['chronos_hourglass_guard', 'tragoul_last_rites', 'rift_void_skin']
let freshToken = 0

/*
 * Ledger kinds mutation (pairs and pair abilities) and mutation-upgrade.
 * Pairs: the real mutate/unmutate paths through /adaptqa proof, checked against SkillMutations' rules.
 * Abilities: the demo scenario with the ability learned, then a control run without it; the effect asserts must hold
 * with and fail without, and the fired stamp alone never passes.
 * Upgrades: an unbought control run, the demo scenario at level 1 and at its demo level (the max), plus the upgrade's tool
 * when it has one. Overcharge runs with the fuel, then again with no fuel in the pack as its control.
 */

export const kinds = ['mutation', 'mutation-upgrade']

const GAMEPLAY = 'bukkit/src/test/gameplay'
const MODULE_FILES = [`${GAMEPLAY}/ledger-cases-mutation.mjs`, `${GAMEPLAY}/ledger-beats.mjs`, `${GAMEPLAY}/ledger-observe.mjs`]
/** The real-client lane's cases for rows whose click input the bot cannot send; only rows that name one depend on it. */
const CLIENT_INPUT_FILE = 'bukkit/src/test/client/ui/proof_mutation_inputs.py'
const CLIENT_INPUTS = new Set(['interaction', 'sneakUse'])
const namesClientInput = scenario => [...(scenario?.prelude ?? []), ...(scenario?.beats ?? [])].some(beat => CLIENT_INPUTS.has(beat?.input))

/** SkillMutations' level rule, AdaptConfig.Mutations.requiredSkillLevel (default 15). */
export const REQUIRED_LEVEL = Number(process.env.ADAPT_PROOF_MUTATION_LEVEL || 15)
const LEAD_KNOWLEDGE = 9
const PARTNER_KNOWLEDGE = 5
const HIGHER_LEVEL_GAP = 5
const SLOTS = ['first', 'second', 'third']
/** AdaptPlayer.UPDATE_INTERVAL_MS is 1s; two windows plus margin for a loaded server. */
const LEVEL_REWARD_SETTLE_MS = 2_500

const settle = (ctx, ms) => new Promise((resolve, reject) => {
  if (ctx.signal?.aborted) return reject(ctx.signal.reason ?? new Error('aborted'))
  const timer = setTimeout(resolve, ms)
  ctx.signal?.addEventListener?.('abort', () => { clearTimeout(timer); reject(ctx.signal.reason ?? new Error('aborted')) }, { once: true })
})

/** Upgrade -> crafted tool items (MutationKit tools, from the mutation inventory). */
export const UPGRADE_TOOLS = Object.freeze({
  'adapt:hunter/upgrade/apex_predator': ['adapt:hunter/tool/trackers_compass'],
  'adapt:pickaxe/upgrade/earthshaker': ['adapt:pickaxe/tool/prospectors_charge'],
  'adapt:crafting/upgrade/field_workshop': ['adapt:crafting/tool/artisans_ledger'],
  'adapt:herbalism/upgrade/harvest_moon': ['adapt:herbalism/tool/scarecrow'],
  'adapt:ranged/upgrade/hunters_web': ['adapt:ranged/tool/snare_arrow'],
  'adapt:excavation/upgrade/landshaper': ['adapt:excavation/tool/grading_stakes'],
  'adapt:seaborne/upgrade/leviathan': ['adapt:seaborne/tool/tide_shrine'],
  'adapt:brewing/upgrade/master_distiller': ['adapt:brewing/tool/bandolier'],
  'adapt:discovery/upgrade/omniscience': ['adapt:discovery/tool/explorers_atlas'],
  'adapt:taming/upgrade/one_mind': ['adapt:taming/tool/whistle'],
  'adapt:stealth/upgrade/phantom_decoy': ['adapt:stealth/tool/smoke_pellet'],
  'adapt:rift/upgrade/pocket_realm': ['adapt:rift/tool/anchor', 'adapt:rift/tool/eye'],
  'adapt:architect/upgrade/skyhook': ['adapt:architect/tool/masons_template'],
  'adapt:agility/upgrade/skyrunner': ['adapt:agility/tool/grappling_line'],
  'adapt:ranged/upgrade/stormshot': ['adapt:ranged/tool/quiver'],
  'adapt:swords/upgrade/tempest_flow': ['adapt:swords/tool/whetstone'],
  'adapt:ranged/upgrade/trueflight': ['adapt:ranged/tool/ricochet_arrow'],
})

/** What a ledger id names: a pair, a pair ability, an upgrade or an upgrade overcharge. */
export function classify(entry) {
  const pair = /^adapt:mutated\/([a-z_]+)\/adapt\/([a-z_]+)$/.exec(entry.id)
  if (pair) return { type: 'pair', lead: pair[1], partner: pair[2] }
  const ability = /^adapt:mutated\/([a-z_]+)\/adapt\/([a-z_]+)\/signature\/(first|second|third)$/.exec(entry.id)
  if (ability) return { type: 'ability', lead: ability[1], partner: ability[2], slot: ability[3], learnId: abilityLearnId(entry.id) }
  if (entry.id.includes('#overcharge')) return { type: 'overcharge', upgrade: entry.id.split('#')[0] }
  if (/^adapt:[a-z_]+\/upgrade\/[a-z_]+$/.exec(entry.id)) return { type: 'upgrade' }
  return { type: 'unknown' }
}

/** The id /adaptqa learns and stamps for a pair ability: the ledger id without its signature segment. */
export const abilityLearnId = id => id.replace('/signature/', '/')

/** Repo-relative files that define this entry's case. */
export function caseFiles(entry) {
  const type = classify(entry).type
  if (type === 'pair' || type === 'unknown') return [...MODULE_FILES]
  const { path, missing, scenario } = lookupScenario(PROJECT_ROOT, entry)
  if (missing || !path) return [...MODULE_FILES]
  return namesClientInput(scenario) ? [...MODULE_FILES, CLIENT_INPUT_FILE, path] : [...MODULE_FILES, path]
}

const PROJECT_ROOT = fileURLToPath(new URL('../../../..', import.meta.url)).replace(/\/$/, '')

/** Asserts a scenario proves with: everything but the fired stamp. */
export const effectAsserts = scenario => proofAsserts(scenario).filter(assertion => assertion.probe !== 'fired')

/** Ability verdict: every assert holds with the ability, and the effect asserts do not all hold in the control run. */
export function abilityVerdict(learned, control, assertions = []) {
  const effects = run => run.asserts.filter(item => item.probe !== 'fired')
  if (learned.status === 'blocked') return { status: 'blocked', reason: learned.reason }
  const invalidControl = assertions.find((item, index) => item.controlMatch !== undefined
    && !pythonRegex(item.controlMatch).test(control.asserts[index]?.after ?? ''))
  if (control.status !== 'blocked' && invalidControl) {
    return { status: 'fail', reason: `control did not establish: ${invalidControl.text}` }
  }
  if (!learned.asserts.length && learned.reason) return { status: 'fail', reason: `with the ability: ${learned.reason}${learned.failures?.[0]?.reply ? ` (${learned.failures[0].reply})` : ''}` }
  if (!effects(learned).length) return { status: 'fail', reason: 'the scenario asserts only the fired stamp; no effect assertion' }
  if (learned.status !== 'pass') return { status: 'fail', reason: `with the ability: ${learned.reason ?? firstFailure(learned)}` }
  if (control.status === 'blocked') return { status: 'blocked', reason: `control: ${control.reason}` }
  if (control.reason && !control.asserts.length) return { status: 'fail', reason: `control run did not reach its assertions: ${control.reason}` }
  if (effects(control).every(item => item.ok)) return { status: 'fail', reason: 'the effect also holds without the ability (control run passed every effect assert)' }
  return { status: 'pass' }
}

/**
 * The value one judged effect assert actually observed, or undefined when nothing was read: the number it measured, for
 * exists/match/changed the observed presence/match/change, else the value read after the take. A judged assert exists
 * only when its capture succeeded (capture throws otherwise), so a snapshot or client path absent after the take was read
 * and found absent: a delta whose counter is absent before and after is 0 (measure() takes an absent start as 0), any
 * other absent path reads 'absent'. Command probes and unjudged asserts give undefined.
 */
export function observedValue(item) {
  if (!item) return undefined
  const op = String(item.op ?? '')
  if (op === 'exists') return item.ok === true
  if (Number.isFinite(item.measured?.value)) return item.measured.value
  if (item.after === undefined || item.after === null) return undefined
  if (op === 'match' || op === 'changed') return item.ok === true
  if (item.after !== 'missing') return item.after
  if (item.probe !== 'snapshot' && item.probe !== 'client') return undefined
  return op.startsWith('delta') && (item.before === 'missing' || item.before === undefined) ? 0 : 'absent'
}

/** Whether a judged assert's value was inferred from its path being absent after the take (not a value read off the document). */
export const readFromAbsence = item => Boolean(item) && item.after === 'missing' && (item.probe === 'snapshot' || item.probe === 'client')
  && !Number.isFinite(item.measured?.value) && item.op !== 'match' && item.op !== 'changed'

const dotted = path => Array.isArray(path) ? path.join('.') : String(path ?? '')

/**
 * Proof that a run's document really lacked an assert's path: { ok, complete, required, fields } from the sources the run
 * recorded (ledger-beats noteSource). ok: both phases read that document; complete: both phases hold the same non-empty
 * sections; required: the parent of every path the scenario reads from that document; fields: the sections and parents
 * present in both phases. undefined when the run kept no record of that document.
 */
export function absenceProof(run, item) {
  const probe = item?.probe
  const before = run?.sources?.before?.[probe]
  const after = run?.sources?.after?.[probe]
  if (!before || !after) return undefined
  const sections = new Set(before.sections ?? [])
  const complete = sections.size > 0 && (after.sections ?? []).length === sections.size && (after.sections ?? []).every(key => sections.has(key))
  const required = [...new Set((run.asserts ?? []).filter(other => other.probe === probe && Array.isArray(other.path) && other.path.length > 1 && other.path[0] !== 'seen')
    .map(other => dotted(other.path.slice(0, -1))))]
  const fields = [...new Set([...(after.sections ?? []), ...(after.present ?? []).filter(path => (before.present ?? []).includes(path))])]
  return { ok: before.ok === true && after.ok === true, complete, required, fields }
}

/** Whether a scenario run got through its setup and took its readings: not blocked, setup commands accepted, no stalled client or maxTicks abort. */
export function runSetupOk(run) {
  if (!run || run.status === 'blocked' || !(run.asserts ?? []).length) return false
  return !/setup command refused|physics stalled|maxTicks .* exceeded/.test(String(run.reason ?? ''))
}

/**
 * What the control run showed against the run with the ability (or upgrade). setupOk: both runs got through their setup and
 * took their readings. measure: the effect assert compared; positive/negative: the value it observed with and without the
 * feature, both actually read; differs: the two values are not equal. The measure is the first effect assert that holds
 * with the feature and reads differently without it, else the first one observed in both runs. effects lists every
 * effect's reading in both runs.
 */
export function controlEvidence(learned, control) {
  const effects = run => (run?.asserts ?? []).filter(item => item.probe !== 'fired')
  const reading = item => item ? { ok: item.ok, value: observedValue(item) ?? null } : null
  const ran = control?.status !== 'blocked' && effects(control).length > 0
  const setupOk = runSetupOk(learned) && runSetupOk(control)
  const withAbility = effects(learned)
  const without = effects(control)
  const pairs = withAbility.map((item, index) => ({ text: item.text, ok: item.ok, positive: observedValue(item), negative: observedValue(without[index]), items: { positive: item, negative: without[index] } }))
    .filter(pair => pair.positive !== undefined && pair.negative !== undefined)
  const chosen = pairs.find(pair => pair.ok && !isDeepStrictEqual(pair.positive, pair.negative)) ?? pairs[0] ?? null
  const runs = { positive: learned, negative: control }
  const absent = chosen ? ['positive', 'negative'].filter(side => readFromAbsence(chosen.items[side])) : []
  const snapshots = Object.fromEntries(absent.map(side => [side, absenceProof(runs[side], chosen.items[side]) ?? null]))
  return {
    ran,
    setupOk,
    measure: chosen?.text ?? null,
    positive: chosen ? chosen.positive : null,
    negative: chosen ? chosen.negative : null,
    differs: Boolean(ran && setupOk && chosen && !isDeepStrictEqual(chosen.positive, chosen.negative)),
    ...(absent.length ? { absent, snapshots } : {}),
    controlReason: control?.reason ?? null,
    effects: withAbility.map((item, index) => ({ text: item.text, withAbility: reading(item), control: ran ? reading(without[index]) : null })),
  }
}

/** Upgrade scaling: for every assert with a known direction, the max-level measurement is at least as strong as level 1. */
export function scalingVerdict(low, high) {
  const compared = []
  high.asserts.forEach((item, index) => {
    const a = low.asserts[index]?.measured
    const b = item.measured
    if (!a || !b) return
    const ok = b.direction === 0 ? null : b.direction > 0 ? b.value >= a.value : b.value <= a.value
    compared.push({ text: item.text, level1: a.value, max: b.value, direction: b.direction, ok })
  })
  const gated = compared.filter(item => item.ok !== null)
  return { compared, gated: gated.length, ok: gated.every(item => item.ok) }
}

const firstFailure = run => {
  const failed = run.asserts.find(item => !item.ok)
  return failed ? `${failed.text}: ${failed.detail}` : run.reason ?? 'failed'
}

const slim = run => ({ status: run.status, reason: run.reason, asserts: run.asserts, marks: run.marks, ticks: run.ticks, reasons: run.reasons, failures: run.failures, origin: run.origin, trace: run.trace, seen: run.seen, sources: run.sources })

function keepTranscript(ctx, name, run) {
  if (!ctx.reportDir || !run?.transcript) return null
  const file = join(ctx.reportDir, `${name}-transcript.json`)
  writeFileSync(file, JSON.stringify(run.transcript, null, 1))
  return file
}

async function call(ctx, steps, method, ...args) {
  const label = `${method} ${args.map(value => typeof value === 'object' ? value?.bot?.username : value).join(' ')}`
  if (typeof ctx.qa?.[method] !== 'function') throw new Error(`ledger-qa has no ${method}()`)
  try {
    const reply = await ctx.qa[method](...args)
    steps.push({ call: label, reply })
    return { ok: reply?.ok !== false, reply, text: JSON.stringify(reply ?? null) }
  } catch (error) {
    if (error?.name === 'AbortError' || ctx.signal?.aborted) throw error
    steps.push({ call: label, error: error?.message ?? String(error) })
    return { ok: false, error: error?.message ?? String(error), text: error?.message ?? String(error) }
  }
}

/** A parent skill's probe entry (keyed by path); a mutated line is read from probe.mutations instead. */
const skillState = (probe, skill) => probe?.skills?.[bare(skill)] ?? null

const bare = value => String(value ?? '').replace(/^adapt:/, '')

const mutationOf = (probe, lead, partner) => (probe?.mutations ?? []).find(item => bare(item.lead) === lead && bare(item.partner) === partner) ?? null

/** Level the probe shows for an id, wherever it lists it (line upgrades, line abilities, adaptations); 0 when absent. */
export function heldLevel(probe, id) {
  const ids = [id, abilityLearnId(id), id.replace(/\/(first|second|third)$/, '/signature/$1')]
  for (const mutation of probe?.mutations ?? []) {
    for (const table of [mutation.upgrades, mutation.abilities]) {
      for (const key of ids) if (table && Number(table[key]) > 0) return Number(table[key])
    }
  }
  for (const key of ids) if (Number(probe?.adaptations?.[key]) > 0) return Number(probe.adaptations[key])
  return 0
}

/**
 * Pair control: the first ability's held level after learning it at 1 without the line (negative) and on the line
 * (positive). A level is null when its probe returned nothing; setupOk needs both probes and the mutate to have succeeded.
 */
export function pairControl(ability, unmutated, mutated, setupOk = true) {
  const observed = Number.isFinite(unmutated) && Number.isFinite(mutated)
  return { ran: true, setupOk: Boolean(setupOk) && observed, measure: `${ability} held level after learn 1`,
    positive: Number.isFinite(mutated) ? mutated : null, negative: Number.isFinite(unmutated) ? unmutated : null,
    differs: Boolean(setupOk) && observed && mutated !== unmutated,
    positivePath: 'on the mutated line', negativePath: 'without the mutation' }
}

/** Result names of SkillMutations.mutate and SkillMasterworks.masterwork that mean the call was refused. */
export const MUTATE_REFUSALS = /UNKNOWN_SKILL|UNAVAILABLE_SKILL|SAME_SKILL|INCOMPATIBLE|DENIED|ALREADY_MUTATED|MASTERWORKED|LEVEL_TOO_LOW|LIMIT_REACHED|CANCELLED/
export const MASTERWORK_REFUSALS = /ALREADY_MASTERWORKED|(?:^|[^A-Z_])MUTATED|LEVEL_TOO_LOW|UNKNOWN_SKILL|CANCELLED/

/** Whether a qa call was refused, optionally for the named reason. */
export function refusedFor(result, refusals, word) {
  const refused = !result.ok || refusals.test(result.text)
  return refused && (!word || result.text.includes(word))
}

/** Pair entry: level rule, masterwork exclusivity both ways, mutate numbers, offers, kept originals, unmutate split. */
export async function provePair(entry, ctx, { lead, partner }) {
  const steps = []
  const checks = []
  const check = (name, ok, observed, expected) => { checks.push({ name, ok: Boolean(ok), observed, expected }); return ok }
  const actor = ctx.actor
  const probe = async () => (await call(ctx, steps, 'probe', actor)).reply
  const abilities = SLOTS.map(slot => `${entry.id}/${slot}`)
  const upgrades = [...ctx.ledger.values()].filter(item => item.kind === 'mutation-upgrade' && !item.id.includes('#')
    && [lead, partner].includes(item.skill)).map(item => item.id)
  const originals = skill => [...ctx.ledger.values()].filter(item => item.kind === 'adaptation' && item.skill === skill).map(item => item.id)
  const name = /^(.+?) \(lead /.exec(entry.what ?? '')?.[1] ?? null
  const line = `adapt:${lead}+adapt:${partner}`

  const before = await call(ctx, steps, 'learn', actor, abilities[0], 1)
  const unmutatedProbe = await probe()
  const unmutatedLevel = unmutatedProbe ? heldLevel(unmutatedProbe, abilities[0]) : null
  check('ability not learnable before the mutation', !before.ok || unmutatedLevel === 0, before.text, 'refused')

  await call(ctx, steps, 'skill', actor, lead, REQUIRED_LEVEL - 1)
  await call(ctx, steps, 'skill', actor, partner, REQUIRED_LEVEL + HIGHER_LEVEL_GAP)
  const low = await call(ctx, steps, 'mutate', actor, lead, partner)
  check(`mutate refused with lead at ${REQUIRED_LEVEL - 1}`, refusedFor(low, MUTATE_REFUSALS, 'LEVEL_TOO_LOW') && !mutationOf(await probe(), lead, partner), low.text, 'LEVEL_TOO_LOW')

  await call(ctx, steps, 'skill', actor, lead, REQUIRED_LEVEL + HIGHER_LEVEL_GAP)
  await call(ctx, steps, 'skill', actor, partner, REQUIRED_LEVEL)
  const masterwork = await call(ctx, steps, 'masterwork', actor, partner, 'on')
  if (masterwork.ok && skillState(await probe(), partner)?.masterworked === true) {
    const blocked = await call(ctx, steps, 'mutate', actor, lead, partner)
    check('mutate refused while the partner is masterworked', refusedFor(blocked, MUTATE_REFUSALS, 'MASTERWORKED') && !mutationOf(await probe(), lead, partner), blocked.text, 'MASTERWORKED')
    await call(ctx, steps, 'masterwork', actor, partner, 'off')
  } else {
    checks.push({ name: 'masterworked skill cannot be mutated', ok: null, observed: masterwork.text, expected: 'masterwork on succeeds first', skipped: 'masterwork unavailable on this build' })
  }
  await call(ctx, steps, 'skill', actor, lead, REQUIRED_LEVEL + HIGHER_LEVEL_GAP)
  await call(ctx, steps, 'skill', actor, partner, REQUIRED_LEVEL)
  // a set level pays its level-up knowledge on the player's next update, so it must land before knowledge is set
  await settle(ctx, LEVEL_REWARD_SETTLE_MS)
  await call(ctx, steps, 'knowledge', actor, lead, LEAD_KNOWLEDGE)
  await call(ctx, steps, 'knowledge', actor, partner, PARTNER_KNOWLEDGE)
  const parents = await probe()
  const leadXp = skillState(parents, lead)?.xp
  const partnerXp = skillState(parents, partner)?.xp

  const mutated = await call(ctx, steps, 'mutate', actor, lead, partner)
  check('mutate succeeds with both skills at the mutation level', !refusedFor(mutated, MUTATE_REFUSALS), mutated.text, 'MUTATED')
  const after = await probe()
  const held = mutationOf(after, lead, partner)
  check('the mutated line exists', Boolean(held), after?.mutations, { lead, partner })
  check('the line id is lead+partner', held?.line === line && mutated.reply?.line === line, { probe: held?.line, reply: mutated.reply?.line }, line)
  if (name) {
    const shown = held?.name ?? mutated.reply?.name ?? mutated.reply?.line?.name
    if (shown !== undefined) check('the mutated line carries its name', shown === name, shown, name)
    else checks.push({ name: 'the mutated line carries its name', ok: null, expected: name, skipped: 'neither the mutate reply nor the probe exposes the line name' })
  }
  check('the line takes the lower parent\'s level (partner)', held?.level === REQUIRED_LEVEL && mutated.reply?.level === REQUIRED_LEVEL, { probe: held?.level, reply: mutated.reply?.level }, REQUIRED_LEVEL)
  check('the line takes the lower parent\'s knowledge (partner)', held?.knowledge === PARTNER_KNOWLEDGE, held?.knowledge, PARTNER_KNOWLEDGE)
  check('both parents point at the line', skillState(after, lead)?.mutatedInto === line && skillState(after, partner)?.mutatedInto === line,
    { lead: skillState(after, lead)?.mutatedInto, partner: skillState(after, partner)?.mutatedInto }, line)

  const reverse = await call(ctx, steps, 'masterwork', actor, lead, 'on')
  const reverseProbe = await probe()
  const reverseHeld = skillState(reverseProbe, lead)?.masterworked === true
  check('a skill in a mutation cannot be masterworked', refusedFor(reverse, MASTERWORK_REFUSALS, 'MUTATED') && !reverseHeld, reverse.text, 'MUTATED')
  if (reverseHeld) await call(ctx, steps, 'masterwork', actor, lead, 'off')

  for (const skill of [lead, partner]) {
    // SkillUpgrades.kept: originals no upgrade fuses run free at their kept floor (learn at 1 is NO_CHANGE) and can be
    // raised; fused originals are SKILL_LINE_UNAVAILABLE.
    let kept = null
    const fused = []
    for (const id of originals(skill)) {
      const free = await call(ctx, steps, 'learn', actor, id, 1)
      if (free.reply?.result === 'SKILL_LINE_UNAVAILABLE') { fused.push(id); continue }
      if (free.reply?.result !== 'NO_CHANGE') continue
      const max = Number(free.reply.maxLevel)
      const raised = await call(ctx, steps, 'learn', actor, id, max)
      kept = { id, max, raise: raised.reply?.result, held: heldLevel(await probe(), id) }
      break
    }
    const all = originals(skill).length
    // a skill whose upgrades fuse every original (golemancy) keeps none; then every one must be unavailable on the line
    if (!kept && all > 0 && fused.length === all) check(`every ${skill} original is fused into an upgrade`, true, { fused: fused.length, originals: all }, 'all unavailable')
    else check(`a kept ${skill} original runs free on the line and can be raised`, kept && (kept.raise === 'NO_CHANGE' || (kept.raise === 'LEARNED' && kept.held === kept.max)),
      { kept, fused: fused.length }, 'an original at its free floor, raised to its max')
  }
  for (const id of [...upgrades, ...abilities.map(abilityLearnId)]) {
    const learned = await call(ctx, steps, 'learn', actor, id, 1)
    check(`${id} is offered on the line`, learned.ok, learned.text, 'learned')
  }
  const offered = await probe()
  check(`${upgrades.length} upgrades held at 1`, upgrades.length === 6 && upgrades.every(id => heldLevel(offered, id) === 1), upgrades.map(id => [id, heldLevel(offered, id)]), 6)
  check('3 abilities held at 1', abilities.every(id => heldLevel(offered, id) === 1), abilities.map(id => [id, heldLevel(offered, id)]), 3)

  const split = await call(ctx, steps, 'unmutate', actor, lead)
  check('unmutate succeeds', split.ok && !/NOT_MUTATED|CANCELLED/.test(split.text), split.text, 'UNMUTATED')
  const restored = await probe()
  const total = Number(split.reply?.mergedKnowledgeBefore?.[line] ?? mutationOf(offered, lead, partner)?.knowledge) || 0
  check('the mutation is gone', !mutationOf(restored, lead, partner), restored?.mutations, [])
  check('the lead returns at its pre-merge level', skillState(restored, lead)?.level === REQUIRED_LEVEL + HIGHER_LEVEL_GAP, skillState(restored, lead)?.level, REQUIRED_LEVEL + HIGHER_LEVEL_GAP)
  check('the partner returns at its pre-merge level', skillState(restored, partner)?.level === REQUIRED_LEVEL, skillState(restored, partner)?.level, REQUIRED_LEVEL)
  check('the line knowledge is split, the odd point to the lead', skillState(restored, partner)?.knowledge === Math.floor(total / 2)
    && skillState(restored, lead)?.knowledge === total - Math.floor(total / 2),
  { lead: skillState(restored, lead)?.knowledge, partner: skillState(restored, partner)?.knowledge }, { lead: total - Math.floor(total / 2), partner: Math.floor(total / 2), lineKnowledge: total })
  check('no ability is held after unmutate', abilities.every(id => heldLevel(restored, id) === 0), abilities.map(id => [id, heldLevel(restored, id)]), 0)
  const late = await call(ctx, steps, 'learn', actor, abilityLearnId(abilities[0]), 1)
  check('ability not learnable after unmutate', !late.ok || heldLevel(await probe(), abilities[0]) === 0, late.text, 'refused')

  const failed = checks.filter(item => item.ok === false)
  const evidence = { lead, partner, line, name, requiredLevel: REQUIRED_LEVEL, parentsXp: { lead: leadXp, partner: partnerXp },
    control: pairControl(abilities[0], unmutatedLevel, offered ? heldLevel(offered, abilities[0]) : null,
      !refusedFor(mutated, MUTATE_REFUSALS) && Boolean(held)), checks, steps }
  if (failed.length) return { status: 'fail', evidence: { reason: failed.map(item => item.name).join('; '), ...evidence } }
  return { status: 'pass', evidence }
}

async function proveAbility(entry, ctx, info, found) {
  const scenario = found.scenario
  const reasons = realClientReasons(scenario)
  const base = { scenario: found.reference, scenarioFile: found.path, learnId: info.learnId }
  if (reasons.length) return { status: 'blocked', evidence: { reason: 'needs real client', reasons, ...base } }
  if (!effectAsserts(scenario).length) return { status: 'fail', evidence: { reason: 'the scenario asserts only the fired stamp; no effect assertion', ...base } }
  const control = withLearnLevel(scenario, info.learnId, 0)
  if (!control.touched) return { status: 'fail', evidence: { reason: `the scenario has no "adaptqa demo learn {actor} ${info.learnId}" grant to drop for the control run`, ...base } }
  // the control runs first: an ability's scheduled effects (pulses, lingering clouds) outlive its run and would
  // otherwise play on into the control run
  const controlRun = await runScenario(ctx, control.scenario, { label: 'proof-control' })
  keepTranscript(ctx, 'control', controlRun)
  await ctx.qa.reset(ctx.actor)
  await ctx.qa.reset(ctx.opponent)
  const learned = await runScenario(ctx, scenario, { label: 'proof-ability' })
  const learnedFile = keepTranscript(ctx, 'learned', learned)
  const verdict = abilityVerdict(learned, controlRun, proofAsserts(scenario))
  return { status: verdict.status, evidence: { reason: verdict.reason, ...base, control: controlEvidence(learned, controlRun),
    learned: slim(learned), controlRun: slim(controlRun), transcript: learnedFile, controlGrants: control.scenario.grants } }
}

/** Resets both players and clears the actor's cooldowns and death-save deadlines between samples. */
async function freshSample(ctx) {
  await ctx.qa.reset(ctx.actor)
  await ctx.qa.reset(ctx.opponent)
  await ctx.qa.cooldowns(ctx.actor)
  if (!ctx.context) return
  const name = playerName(ctx.actor)
  for (const slot of DEATH_SAVE_SLOTS) {
    const token = `fs${(++freshToken).toString(36)}`
    await fixtureJson(ctx.context, `/adaptqa proof durability ${name} deathsave ${slot} ${token}`, `PROOF ${token}`, 20000)
  }
}

export function whetstoneGrind(state) {
  if (!state?.startsWith('flint|')) return null
  try {
    const root = JSON.parse(state.slice('flint|'.length))
    const custom = root?.type === 'compound' ? root.value : root
    const values = custom?.PublicBukkitValues
    const pdc = values?.type === 'compound' ? values.value : values
    const entry = pdc?.['adapt:swords/tool/whetstone']
    const stored = entry?.type === 'string' ? entry.value : entry
    if (typeof stored !== 'string') return null
    const grind = JSON.parse(stored)?.grind
    return typeof grind === 'string' ? grind : null
  } catch (error) {
    if (error instanceof SyntaxError) return null
    throw error
  }
}

async function proveUpgrade(entry, ctx, found) {
  const scenario = found.scenario
  const reasons = realClientReasons(scenario)
  const base = { scenario: found.reference, scenarioFile: found.path }
  if (reasons.length) return { status: 'blocked', evidence: { reason: 'needs real client', reasons, ...base } }
  const learnLevels = (scenario.grants ?? []).map(grant => new RegExp(`^adaptqa demo learn \\{actor\\} ${entry.id.replace(/[/.]/g, '\\$&')} (\\d+)$`).exec(grant)).filter(Boolean).map(match => Number(match[1]))
  const max = Math.max(scenario.level ?? 0, ...learnLevels)
  // control: the same scenario with the upgrade unbought (its learn grant dropped, no claim), run first as for abilities
  const controlRun = await runScenario(ctx, withLearnLevel(scenario, entry.id, 0).scenario, { label: 'proof-upgrade-control' })
  keepTranscript(ctx, 'control', controlRun)
  await freshSample(ctx)
  const lowScenario = withLearnLevel(scenario, entry.id, 1).scenario
  const low = await runScenario(ctx, { ...lowScenario, level: 1 }, { label: 'proof-upgrade-1', claimId: entry.id })
  keepTranscript(ctx, 'level-1', low)
  await freshSample(ctx)
  const high = await runScenario(ctx, scenario, { label: 'proof-upgrade-max', claimId: entry.id })
  const highFile = keepTranscript(ctx, 'level-max', high)
  const evidence = { ...base, maxLevel: max, control: controlEvidence(high, controlRun), level1: slim(low), max: slim(high), controlRun: slim(controlRun), transcript: highFile }
  if (high.status === 'blocked') return { status: 'blocked', evidence: { reason: high.reason, ...evidence } }
  if (high.status !== 'pass') return { status: 'fail', evidence: { reason: `at level ${max}: ${high.reason ?? firstFailure(high)}`, ...evidence } }
  if (low.status === 'fail' && !low.asserts.length) return { status: 'fail', evidence: { reason: `level 1 run did not reach its assertions: ${low.reason}`, ...evidence } }
  const scaling = scalingVerdict(low, high)
  evidence.scaling = scaling
  if (!scaling.ok) return { status: 'fail', evidence: { reason: 'the effect at max level is weaker than at level 1', ...evidence } }
  const tools = UPGRADE_TOOLS[entry.id] ?? []
  if (tools.length) {
    const steps = []
    await ctx.qa.reset(ctx.actor)
    const toolChecks = []
    for (const item of tools) {
      const variant = item === 'adapt:swords/tool/whetstone' ? 'keen' : null
      const given = await call(ctx, steps, 'give', ctx.actor, item, 1, ...(variant ? [variant] : []))
      const probe = (await call(ctx, steps, 'probe', ctx.actor)).reply
      const inventory = probe?.inventory ?? []
      if (variant) {
        const slot = given.reply?.slots?.find(slot => slot.custom === true && slot.id === item && slot.count === 1)
        const server = inventory.find(entry => entry.slot === slot?.slot && entry.custom === true && entry.id === item && entry.count === 1)
        const clientSlot = server && (server.slot < 9 ? server.slot + 36 : server.slot)
        const state = server ? botItemState(ctx.actor.bot.inventory.slots[clientSlot]) : null
        const grind = whetstoneGrind(state)
        const granted = given.ok && given.reply?.item === item + '/' + variant
          && given.reply.given === 1 && given.reply.dropped === 0
        toolChecks.push({ item, variant, given: granted, inInventory: Boolean(server) && grind === 'KEEN', grind, state })
      } else {
        const present = inventory.some(slot => slot.custom === item || slot.id === item)
        toolChecks.push({ item, given: given.ok, inInventory: present })
      }
    }
    evidence.tools = { checks: toolChecks, steps }
    if (!toolChecks.every(item => item.given && item.inInventory)) return { status: 'fail', evidence: { reason: 'the upgrade tool could not be given or is not in the inventory', ...evidence } }
  }
  return { status: 'pass', evidence }
}

const FUEL_ASSERT = /\bFuel\b/
const FUEL_ITEM = /^clear \{actor\} (minecraft:[a-z_]+) 0$/

/** The Fuel item an overcharge scenario counts, read from its `clear {actor} <item> 0` assert whose text names the Fuel. */
export function fuelItem(scenario) {
  for (const item of scenario.assert ?? []) {
    const match = FUEL_ASSERT.test(item.text ?? '') && FUEL_ITEM.exec(item.command ?? '')
    if (match) return match[1]
  }
  return null
}

/** The scenario with every command that hands the actor `fuel` dropped, so it runs with no Fuel to spend. */
export function withoutFuel(scenario, fuel) {
  const gives = command => new RegExp(`^(give \\{actor\\} ${fuel}\\b|item replace entity \\{actor\\} \\S+ with ${fuel}\\b)`).test(String(command))
  return { ...scenario, grants: (scenario.grants ?? []).filter(command => !gives(command)), pre: (scenario.pre ?? []).filter(command => !gives(command)) }
}

const fuelFree = run => run && { ...run, asserts: (run.asserts ?? []).filter(item => !FUEL_ASSERT.test(item.text ?? '')) }

/**
 * Overcharge: the upgrade at its scenario level with the partner's Fuel carried; every effect assert (fuel spent, the
 * stronger value) must hold. The control is the same scenario with no Fuel in the pack, read on the non-Fuel asserts.
 */
async function proveOvercharge(entry, ctx, info, found) {
  const scenario = found.scenario
  const reasons = realClientReasons(scenario)
  const base = { scenario: found.reference, scenarioFile: found.path, upgrade: info.upgrade }
  if (reasons.length) return { status: 'blocked', evidence: { reason: 'needs real client', reasons, ...base } }
  if (!effectAsserts(scenario).length) return { status: 'fail', evidence: { reason: 'the scenario asserts only the fired stamp; no effect assertion', ...base } }
  await freshSample(ctx)
  const run = await runScenario(ctx, scenario, { label: 'proof-overcharge', claimId: info.upgrade })
  const transcript = keepTranscript(ctx, 'overcharge', run)
  const evidence = { ...base, run: slim(run), transcript }
  if (run.status === 'blocked') return { status: 'blocked', evidence: { reason: run.reason, ...evidence } }
  if (run.status !== 'pass') return { status: 'fail', evidence: { reason: run.reason ?? firstFailure(run), ...evidence } }
  const fuel = fuelItem(scenario)
  if (!fuel) return { status: 'fail', evidence: { reason: 'the scenario names no Fuel assert to run a fuel-free control against', ...evidence } }
  await freshSample(ctx)
  const controlRun = await runScenario(ctx, withoutFuel(scenario, fuel), { label: 'proof-overcharge-control', claimId: info.upgrade })
  keepTranscript(ctx, 'control', controlRun)
  evidence.controlRun = slim(controlRun)
  evidence.control = controlEvidence(fuelFree(run), fuelFree(controlRun))
  return { status: 'pass', evidence }
}

const SETUP_MARGIN_MS = 60_000
const PAIR_TIMEOUT_MS = 240_000
/** The first case of a server in the nether waits for the cold plate search (ensureStage allows it 300 s); later cases reuse the site. */
const SITE_SEARCH_MS = 300_000
const TICK_MS = 50
const LOAD_FACTOR = 2

/** Case budget for ledger-run: each scenario run's maxTicks plus its settles at half speed, plus setup, per run. */
export function timeoutMs(entry) {
  const info = classify(entry)
  if (info.type === 'pair') return PAIR_TIMEOUT_MS
  if (info.type === 'unknown') return 0
  const found = lookupScenario(PROJECT_ROOT, entry)
  if (found.missing) return 0
  const runs = { ability: 2, upgrade: 4, overcharge: 2 }[info.type]
  const ticks = (found.scenario.maxTicks ?? 400) + PRE_SETTLE_TICKS + NUDGE_TICKS + 2 * SETTLE_TICKS
  const search = found.scenario.world === 'minecraft:the_nether' ? SITE_SEARCH_MS : 0
  return search + runs * (SETUP_MARGIN_MS + ticks * TICK_MS * LOAD_FACTOR)
}

export async function prove(entry, ctx) {
  const info = classify(entry)
  if (info.type === 'pair') return provePair(entry, ctx, info)
  if (info.type === 'unknown') return { status: 'fail', evidence: { reason: `unrecognised mutation id shape ${entry.id}` } }
  const found = lookupScenario(ctx.project, entry)
  if (found.missing) return { status: 'fail', evidence: { reason: 'no scenario', id: entry.id, looked: found.path, reference: found.reference } }
  if (info.type === 'overcharge') return proveOvercharge(entry, ctx, info, found)
  return info.type === 'ability' ? proveAbility(entry, ctx, info, found) : proveUpgrade(entry, ctx, found)
}
