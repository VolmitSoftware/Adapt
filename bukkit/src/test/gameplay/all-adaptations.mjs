import { randomBytes } from 'node:crypto'
import { join } from 'node:path'
import { mkdir, readFile, rename, writeFile } from 'node:fs/promises'
import { assertSkillCoverage } from './skill-matrix.mjs'
import { assertAdaptationEvidence } from './adaptation-evidence.mjs'
import { loadNativeClientEvidence } from './native-client-evidence.mjs'
import { behaviorCases as basicBehaviorCases } from './adaptation-actions.mjs'
import { passiveBehaviorCases } from './adaptation-passive-actions.mjs'
import { combatBehaviorCases } from './adaptation-combat-actions.mjs'
import { blockBehaviorCases } from './adaptation-block-actions.mjs'
import { itemBehaviorCases } from './adaptation-item-actions.mjs'
import { brewingBehaviorCases } from './adaptation-brewing-actions.mjs'
import { movementBehaviorCases } from './adaptation-movement-actions.mjs'
import { rangedBehaviorCases } from './adaptation-ranged-actions.mjs'
import { architectBehaviorCases } from './adaptation-architect-actions.mjs'
import { tamingBehaviorCases } from './adaptation-taming-actions.mjs'
import { chronosBehaviorCases } from './adaptation-chronos-actions.mjs'
import { netherBehaviorCases } from './adaptation-nether-actions.mjs'
import { defenseBehaviorCases } from './adaptation-defense-actions.mjs'
import { harvestBehaviorCases } from './adaptation-harvest-actions.mjs'
import { tragoulBehaviorCases } from './adaptation-tragoul-actions.mjs'
import { knowledgeBehaviorCases } from './adaptation-knowledge-actions.mjs'
import { riftBehaviorCases } from './adaptation-rift-actions.mjs'
import { traversalBehaviorCases } from './adaptation-traversal-actions.mjs'
import { craftingBehaviorCases } from './adaptation-crafting-actions.mjs'
import { earthBehaviorCases } from './adaptation-earth-actions.mjs'
import { projectileBehaviorCases } from './adaptation-projectile-actions.mjs'
import { guardBehaviorCases } from './adaptation-guard-actions.mjs'
import { discoveryBehaviorCases } from './adaptation-discovery-actions.mjs'
import { kineticsBehaviorCases } from './adaptation-kinetics-actions.mjs'
import { feedbackOverrides } from './adaptation-feedback-overrides.mjs'
import { synchronizePlayerVelocity } from './player-velocity.mjs'
import { synchronizePlayerInput } from './player-input.mjs'
import { synchronizePlayerAttributes } from './player-attributes.mjs'
import { readClientAttributes } from './emulated-attributes.mjs'
import { synchronizePlayerPassengers } from './player-passengers.mjs'
import { utilityBehaviorCases } from './adaptation-utility-actions.mjs'
import { natureBehaviorCases } from './adaptation-nature-actions.mjs'
import { integrationBehaviorCases } from './adaptation-integration-actions.mjs'
import { golemancyBehaviorCases } from './adaptation-golemancy-actions.mjs'
import { commandAcrossWorlds, fixtureJson } from './fixture-json.mjs'
import { contractPlan, loadVersionCatalog } from './version-catalog.mjs'
import { serverVersion } from './version-ids.mjs'
import { decodeSoundPacket, observeParticlePackets, isFeedbackReady } from './feedback.mjs'
import { errorsSince, logPosition } from './runtime-log.mjs'
import { captureEvidenceManifest, writeEvidenceManifest } from './evidence-manifest.mjs'
import { holdWindowsUntilFilled, releaseClient, resynchronizeInventory, traceWindowPackets } from './client-reset.mjs'

const libraries = [
  ['adaptation-actions.mjs', basicBehaviorCases], ['adaptation-passive-actions.mjs', passiveBehaviorCases], ['adaptation-combat-actions.mjs', combatBehaviorCases],
  ['adaptation-block-actions.mjs', blockBehaviorCases], ['adaptation-item-actions.mjs', itemBehaviorCases], ['adaptation-brewing-actions.mjs', brewingBehaviorCases],
  ['adaptation-movement-actions.mjs', movementBehaviorCases], ['adaptation-ranged-actions.mjs', rangedBehaviorCases], ['adaptation-architect-actions.mjs', architectBehaviorCases],
  ['adaptation-taming-actions.mjs', tamingBehaviorCases], ['adaptation-chronos-actions.mjs', chronosBehaviorCases], ['adaptation-nether-actions.mjs', netherBehaviorCases],
  ['adaptation-defense-actions.mjs', defenseBehaviorCases], ['adaptation-harvest-actions.mjs', harvestBehaviorCases], ['adaptation-tragoul-actions.mjs', tragoulBehaviorCases],
  ['adaptation-knowledge-actions.mjs', knowledgeBehaviorCases], ['adaptation-rift-actions.mjs', riftBehaviorCases], ['adaptation-crafting-actions.mjs', craftingBehaviorCases],
  ['adaptation-earth-actions.mjs', earthBehaviorCases], ['adaptation-projectile-actions.mjs', projectileBehaviorCases], ['adaptation-guard-actions.mjs', guardBehaviorCases],
  ['adaptation-discovery-actions.mjs', discoveryBehaviorCases], ['adaptation-kinetics-actions.mjs', kineticsBehaviorCases], ['adaptation-utility-actions.mjs', utilityBehaviorCases],
  ['adaptation-nature-actions.mjs', natureBehaviorCases], ['adaptation-integration-actions.mjs', integrationBehaviorCases], ['adaptation-traversal-actions.mjs', traversalBehaviorCases],
  ['adaptation-golemancy-actions.mjs', golemancyBehaviorCases],
]
const entries = libraries.flatMap(([, cases]) => [...cases])
export const behaviorCases = new Map(entries.map(([name, testCase]) => [name, feedbackOverrides.has(name) ? { ...testCase, ...feedbackOverrides.get(name) } : testCase]))
for (const name of feedbackOverrides.keys()) if (!entries.some(([candidate]) => candidate === name)) throw new Error(`Feedback override names unknown adaptation ${name}`)
if (behaviorCases.size !== entries.length) throw new Error('Duplicate adaptation behavior handlers')
/** Adaptation id -> the adaptation-*-actions.mjs file (relative to this directory) that registers its activation case. */
export const behaviorSources = new Map(libraries.flatMap(([file, cases]) => [...cases].map(([name]) => [name, file])))

/** The file a case report is written to: the case id with every character a file name or URL treats specially as _. */
export function caseReportFile(name) {
  return `${name.replace(/[^A-Za-z0-9._-]/g, '_')}.json`
}

export function matchesParticle(particle, testCase) {
  return particle.name === testCase.particle?.replace(/^minecraft:/, '')
    && (testCase.particleCount === undefined || particle.count === testCase.particleCount)
    && (testCase.particleColor === undefined || particle.dust?.rgb === testCase.particleColor)
    && (testCase.particleY === undefined || Math.abs(particle.position.y - testCase.particleY) < 0.00001)
    && (testCase.particleOffset === undefined || [particle.offset.x, particle.offset.y, particle.offset.z].every(value => Math.abs(value - testCase.particleOffset) < 0.00001))
    && (testCase.particleSpeed === undefined || Math.abs(particle.speed - testCase.particleSpeed) < 0.00001)
}

/** A display entity (block, item, text) that spawned near an actor, as the visible half of a rig cue. */
export function matchesRig(display, testCase, positions) {
  const kinds = testCase.rig?.kinds
  return (kinds ? kinds.includes(display.name) : /display$/.test(display.name))
    && positions.some(position => Math.hypot(display.position.x - position.x, display.position.y - position.y, display.position.z - position.z) <= (testCase.rig?.within ?? 16))
}

const normalize = name => name?.replace(/^minecraft:/, '')

export function matchesSound(sound, testCase) {
  return testCase.soundAlternatives
    ? testCase.soundAlternatives.some(alternative => matchesSound(sound, alternative))
    : sound.name === normalize(testCase.sound)
    && Math.abs(sound.volume - testCase.soundVolume) < 0.00001
    && (testCase.soundPitchRange ? sound.pitch >= testCase.soundPitchRange[0] && sound.pitch <= testCase.soundPitchRange[1] : Math.abs(sound.pitch - testCase.soundPitch) < 0.00001)
}

let matrixCache
/** The adaptation matrix entries (adaptation-matrix.json), read once. */
export async function loadAdaptationMatrix() {
  matrixCache ??= JSON.parse(await readFile(new URL('./adaptation-matrix.json', import.meta.url), 'utf8')).adaptations
  return matrixCache
}

/**
 * Packet observers, input synchronisers and the snapshot/learn/stage/equip helpers every activation case receives.
 * One session serves any number of cases for one actor/opponent pair; dispose() removes every listener it installed.
 */
export function createAdaptationSession(context, actor, opponent) {
  const absentIntegrations = new Map((process.env.ADAPT_QA_ABSENT_INTEGRATIONS ?? '').split(';').filter(Boolean)
    .map(entry => [entry.slice(0, entry.indexOf('=')), entry.slice(entry.indexOf('=') + 1)]))
  const versionCatalog = loadVersionCatalog(serverVersion())
  const stopInputs = [actor, opponent].flatMap(player => [synchronizePlayerInput(player.bot), synchronizePlayerVelocity(player.bot), synchronizePlayerPassengers(player.bot), holdWindowsUntilFilled(player.bot)])
  const sounds = []
  const particles = []
  const displays = []
  let sequence = 0
  const onSound = packet => sounds.push(decodeSoundPacket(actor.bot.registry, packet))
  actor.bot._client.on('sound_effect', onSound)
  const stopParticles = observeParticlePackets(actor.bot, packet => particles.push(packet))
  const onSpawn = entity => { if (/display$/.test(entity.name ?? '')) displays.push({ name: entity.name, id: entity.id, position: { x: entity.position.x, y: entity.position.y, z: entity.position.z } }) }
  actor.bot.on('entitySpawn', onSpawn)
  const rigPositions = () => [actor, opponent].map(player => player.bot.entity.position)
  const windowTrace = traceWindowPackets(actor.bot)
  async function snapshot(player = actor) {
    const token = `a${++sequence}`
    return readClientAttributes(await fixtureJson(context, `/adaptqa snapshot ${player.bot.username} ${token}`, `SNAPSHOT ${token}`), player.bot)
  }
  async function learn(name, level, preserve = false) {
    const command = preserve ? 'learn-add' : 'learn'
    await context.command(`/adaptqa ${command} ${name} ${level}`, new RegExp(`^ADAPT_QA ${command.toUpperCase()} ${name} ${level}$`), 5000)
  }
  async function learnPrerequisites(testCase) {
    for (const prerequisite of testCase.prerequisites ?? []) {
      if (versionCatalog.get(prerequisite.name)?.status === 'disabled') continue
      await learn(prerequisite.name, prerequisite.level, true)
    }
  }
  async function stage(name) {
    for (const player of [actor, opponent]) releaseClient(player.bot)
    await context.command(`/adaptqa stage ${name}`, new RegExp(`^ADAPT_QA STAGE ${name}$`), name.startsWith('discovery-qa-') ? 60000 : 10000)
    for (const player of [actor, opponent]) await resynchronizeInventory(context, player.bot)
    await actor.bot.waitForTicks(6)
  }
  async function equip(name, player = actor, destination = 'hand') {
    await context.waitUntil(() => player.bot.inventory.items().some(item => item.name === name), { label: `${name} available`, timeoutMs: 5000 })
    await player.bot.equip(player.bot.inventory.items().find(item => item.name === name), destination)
  }
  async function awaitReadiness(current = {}) {
    await context.waitUntil(async () => {
      const state = await snapshot()
      current.readiness = { tps: state.tps, transitionDensity: state.feedbackTransitionDensity }
      return isFeedbackReady(state)
    }, { label: 'server TPS and feedback density recovered for assertions', timeoutMs: 120000, intervalMs: 1000 })
  }
  function dispose() {
    actor.bot._client.off('sound_effect', onSound)
    actor.bot.off('entitySpawn', onSpawn)
    stopParticles()
    windowTrace.stop()
    for (const stop of stopInputs) stop()
    for (const player of [actor, opponent]) {
      player.bot.clearControlStates()
      player.bot.deactivateItem()
      if (player.bot.currentWindow) player.bot.closeWindow(player.bot.currentWindow)
    }
  }
  return { context, actor, opponent, sounds, particles, displays, rigPositions, windowTrace, stopInputs, absentIntegrations, versionCatalog, snapshot, learn, learnPrerequisites, stage, equip, awaitReadiness, dispose }
}

const strictCheck = context => (ok, message, detail) => context.expect(ok, message, detail)

/**
 * The unlearned half of an activation case: the same trigger with the adaptation at level 0 must change nothing.
 * check(ok, message) defaults to context.expect (throws); a caller may pass a collecting function instead.
 */
export async function runControlPhase(session, name, testCase, { current = {}, checkpoint = async () => {}, check = strictCheck(session.context) } = {}) {
  const { actor, opponent, snapshot, equip, stage, sounds, particles, displays } = session
  await session.learnPrerequisites(testCase)
  await stage(testCase.stage)
  if (testCase.prepare) await testCase.prepare({ context: session.context, actor, opponent, snapshot, equip })
  const baseline = await snapshot()
  sounds.length = 0
  particles.length = 0
  displays.length = 0
  const unlearnedResult = await testCase.trigger({ context: session.context, actor, opponent, snapshot, equip })
  current.unlearned = unlearnedResult
  await checkpoint('running', current)
  await actor.bot.waitForTicks(testCase.negativeWindowTicks ?? (testCase.stage === 'seaborne' ? 100 : 12))
  const unlearned = await snapshot()
  if (testCase.attribute) check(Math.abs(unlearned.attributes[testCase.attribute] - baseline.attributes[testCase.attribute]) < 0.00001, `${name} has no unlearned attribute bonus`)
  else if (testCase.effect) check(!unlearned.effects.some(effect => effect.type === testCase.effect), `${name} has no unlearned potion effect`)
  const soundLeak = Boolean(testCase.sound) && testCase.soundControl !== 'per-action-count' && sounds.some(sound => matchesSound(sound, testCase))
  if (testCase.sound && testCase.soundControl !== 'per-action-count') check(!soundLeak, `${name} sound is absent while unlearned`)
  const particleLeak = Boolean(testCase.particle) && particles.some(particle => matchesParticle(particle, testCase))
  if (testCase.particle) check(!particleLeak, `${name} particle is absent while unlearned`)
  const rigCount = testCase.rig ? displays.filter(display => matchesRig(display, testCase, session.rigPositions())).length : 0
  return { unlearnedResult, unlearned, baseline, soundLeak, particleLeak, rigCount, sounds: sounds.slice(0, 32), particles: particles.slice(0, 32) }
}

/**
 * The learned half: stage, learn at `level`, trigger, verify, wait for the declared feedback packets, unlearn again.
 * Strict (default) throws on the first failed assertion exactly as the suite always did. lenient records verify failures,
 * missing feedback and server errors in the returned object instead, so a caller can measure levels that are not expected to pass.
 */
export async function runActivePhase(session, name, level, testCase, specification, control, { current = {}, checkpoint = async () => {}, logStart, lenient = false, preserve = false, keepLearned = false } = {}) {
  const { context, actor, opponent, snapshot, equip, stage, sounds, particles, displays } = session
  const checks = []
  const check = lenient ? (ok, message) => { if (!ok) checks.push(message) } : strictCheck(context)
  const attempt = async (action) => {
    if (!lenient) return action()
    try { return await action() } catch (error) {
      context.signal?.throwIfAborted()
      return { attemptFailed: error.message }
    }
  }
  await stage(testCase.stage)
  if (testCase.prepare) await testCase.prepare({ context, actor, opponent, snapshot, equip })
  const baseline = await snapshot()
  sounds.length = 0
  particles.length = 0
  displays.length = 0
  await session.learn(name, level, preserve)
  await session.learnPrerequisites(testCase)
  const activeResult = await testCase.trigger({ context, actor, opponent, snapshot, equip })
  current.active = activeResult
  await checkpoint('running', current)
  let active
  let verification
  let verifyError
  let pollTimedOut
  if (testCase.verify) {
    if (lenient) {
      try { verification = await testCase.verify({ context, unlearned: control.unlearnedResult, active: activeResult }) } catch (error) {
        context.signal?.throwIfAborted()
        verifyError = error.message
      }
    } else verification = await testCase.verify({ context, unlearned: control.unlearnedResult, active: activeResult })
    active = await snapshot()
  } else {
    const polled = await attempt(() => context.waitUntil(async () => {
      active = await snapshot()
      current.lastPoll = { world: active.world, location: active.location, baseline: testCase.attribute ? baseline.attributes[testCase.attribute] : undefined,
        value: testCase.attribute ? active.attributes[testCase.attribute] : active.effects, discovery: active.discovery?.trailDiscoveries, biome: active.discovery?.trailBiome }
      const polls = current.polls ??= []
      if (polls.length < 80) polls.push({ at: Date.now(), value: current.lastPoll.value, discovery: current.lastPoll.discovery })
      if (testCase.attribute) return testCase.direction === 'decrease'
        ? active.attributes[testCase.attribute] < baseline.attributes[testCase.attribute]
        : active.attributes[testCase.attribute] > baseline.attributes[testCase.attribute]
      return active.effects.some(effect => effect.type === testCase.effect)
    }, { label: `${name} changes ${testCase.attribute ?? testCase.effect}`, timeoutMs: lenient ? 6000 : 15000, intervalMs: 250 }))
    pollTimedOut = polled?.attemptFailed
    active ??= await snapshot()
  }
  if (testCase.soundControl === 'per-action-count') check(Array.isArray(verification?.soundAssertions) && verification.soundAssertions.length >= 2, `${name} requires explicit control and learned sound-count assertions`)
  const feedbackAbsent = verification?.feedbackAbsent
  const particleAbsent = verification?.particleAbsent ?? testCase.particleAbsent
  const particleOptional = Boolean(testCase.particleOptional)
  const feedbackErrors = []
  if (feedbackAbsent) {
    if (testCase.sound) check(!sounds.some(sound => matchesSound(sound, testCase)), `${name} sends no sound: ${feedbackAbsent}`)
    if (testCase.particle) check(!particles.some(particle => matchesParticle(particle, testCase)), `${name} sends no particle: ${feedbackAbsent}`)
  } else {
    const timeoutMs = lenient ? 3000 : 5000
    if (particleAbsent && testCase.particle) check(!particles.some(particle => matchesParticle(particle, testCase)), `${name} sends no particle: ${particleAbsent}`)
    if (testCase.sound) {
      const waited = await attempt(() => context.waitUntil(() => sounds.some(sound => matchesSound(sound, testCase)), { label: `${name} specific sound packet`, timeoutMs }))
      if (waited?.attemptFailed) feedbackErrors.push(waited.attemptFailed)
    }
    if (testCase.particle && !particleAbsent && !particleOptional) {
      const waited = await attempt(() => context.waitUntil(() => particles.some(particle => matchesParticle(particle, testCase)), { label: `${name} specific particle packet`, timeoutMs }))
      if (waited?.attemptFailed) feedbackErrors.push(waited.attemptFailed)
    }
  }
  if (testCase.rig) {
    const waited = await attempt(() => context.waitUntil(() => displays.filter(display => matchesRig(display, testCase, session.rigPositions())).length > (control.rigCount ?? 0), { label: `${name} display rig spawned`, timeoutMs: lenient ? 3000 : 5000 }))
    if (waited?.attemptFailed) feedbackErrors.push(waited.attemptFailed)
  }
  const result = {
    name, prerequisites: testCase.prerequisites ?? [],
    behavior: { status: 'passed', assertions: verification?.assertions ?? ['same trigger has no effect while unlearned', `${testCase.attribute ?? testCase.effect} changed after ${testCase.description ?? 'natural player trigger'}`] },
    sound: { status: testCase.sound ? 'passed' : specification.sounds.length || specification.feedbackPresets.length ? 'unverified' : 'not-applicable', assertions: testCase.sound ? [`received ${sounds.find(sound => matchesSound(sound, testCase))?.name}`, ...(verification?.soundAssertions ?? [])] : [], packets: sounds.slice(0, 32), matchedPackets: testCase.sound ? sounds.filter(sound => matchesSound(sound, testCase)).slice(0, 32) : [] },
    particles: { status: testCase.particle ? 'passed' : specification.particles.length || specification.feedbackPresets.length ? 'unverified' : 'not-applicable', assertions: testCase.particle ? [`received ${testCase.particle}`] : [], packets: particles.slice(0, 32), matchedPackets: testCase.particle ? particles.filter(particle => matchesParticle(particle, testCase)).slice(0, 32) : [] },
    measurements: verification?.measurements ?? { attribute: testCase.attribute, effect: testCase.effect,
      baseline: testCase.attribute ? baseline.attributes[testCase.attribute] : baseline.effects,
      unlearned: testCase.attribute ? control.unlearned.attributes[testCase.attribute] : control.unlearned.effects,
      active: testCase.attribute ? active.attributes[testCase.attribute] : active.effects },
  }
  if (feedbackAbsent) {
    if (testCase.sound) result.sound.assertions = [`no ${normalize(testCase.sound)} sound: ${feedbackAbsent}`]
    if (testCase.particle) result.particles.assertions = [`no ${testCase.particle} particle: ${feedbackAbsent}`]
  }
  const rigSpawned = testCase.rig ? displays.filter(display => matchesRig(display, testCase, session.rigPositions())) : []
  const rigMatched = testCase.rig ? rigSpawned.length > (control.rigCount ?? 0) : null
  if (testCase.rig) result.rigs = { status: rigMatched ? 'passed' : 'unverified', assertions: rigMatched ? [`${rigSpawned.length} display entities (${rigSpawned[0].name}) spawned near the actors against ${control.rigCount ?? 0} while unlearned`] : [], matched: rigSpawned.slice(0, 32), controlCount: control.rigCount ?? 0 }
  if (particleOptional && testCase.particle) result.particles.assertions = [`${testCase.particle} particle optional: ${testCase.particleOptional}`]
  if (particleAbsent && testCase.particle) result.particles.assertions = [`no ${testCase.particle} particle: ${particleAbsent}`]
  const feedback = {
    sounds: sounds.slice(0, 32), particles: particles.slice(0, 32),
    soundMatched: testCase.sound ? sounds.some(sound => matchesSound(sound, testCase)) : null,
    particleMatched: testCase.particle ? particles.some(particle => matchesParticle(particle, testCase)) : null,
    absentBy: feedbackAbsent ?? null, particleAbsentBy: particleAbsent ?? null,
    rigMatched, rigs: displays.slice(0, 32),
  }
  actor.bot.clearControlStates()
  if (!keepLearned) await session.learn(name, 0, preserve)
  if (testCase.attribute && !keepLearned) {
    const removed = await attempt(() => context.waitUntil(async () => Math.abs((await snapshot()).attributes[testCase.attribute] - baseline.attributes[testCase.attribute]) < 0.00001,
      { label: `${name} attribute removed after unlearning`, timeoutMs: 15000, intervalMs: 250 }))
    if (removed?.attemptFailed) feedbackErrors.push(removed.attemptFailed)
    else result.behavior.assertions.push('attribute removed after unlearning')
  }
  if (logStart) {
    result.runtime = await errorsSince(logStart)
    current.runtime = result.runtime
  }
  result.readiness = current.readiness
  if (logStart) check(result.runtime.errors.length === 0, `${name} emitted server errors`, result.runtime.errors)
  return { result, baseline, active, activeResult, verification, verifyError, pollTimedOut, feedback, feedbackErrors, checks }
}

export async function runAdaptationSuite(context, { requireComplete = true, caseNames, nativeClientReport } = {}) {
  if (caseNames && (requireComplete || caseNames.some(name => !behaviorCases.has(name)))) throw new Error('Targeted smoke cases must have registered behavior handlers')
  const matrix = await loadAdaptationMatrix()
  const minecraft = serverVersion()
  const versionCatalog = loadVersionCatalog(minecraft)
  const unknownVersionEntries = [...versionCatalog.keys()].filter(name => !matrix.some(entry => entry.name === name))
  if (unknownVersionEntries.length) throw new Error(`Version catalog names unknown adaptations: ${unknownVersionEntries.join(',')}`)
  const notApplicable = new Set()
  const suffix = randomBytes(4).toString('hex')
  const reportDirectory = new URL(`../../../../build/gameplay/reports/cases-${Date.now()}-${suffix}/`, import.meta.url)
  await mkdir(reportDirectory, { recursive: true })
  const manifest = await captureEvidenceManifest(context.report.server.directory, {
    scope: { suite: 'adaptations', requireComplete, cases: caseNames ?? 'all' },
  })
  const manifestReference = await writeEvidenceManifest(new URL('manifest.json', reportDirectory), manifest)
  context.report.evidenceManifest = manifest
  const nativeEvidence = nativeClientReport ? await loadNativeClientEvidence(nativeClientReport,
    manifest.artifacts.find(artifact => artifact.path === 'plugins/Adapt.jar')?.sha256) : undefined
  async function checkpoint(name, record) {
    const destination = new URL(caseReportFile(name), reportDirectory)
    const temporary = new URL(`${caseReportFile(name)}.tmp`, reportDirectory)
    await writeFile(temporary, JSON.stringify({ ...record, evidenceManifest: manifestReference }, null, 2))
    await rename(temporary, destination)
  }
  process.stderr.write(`[INFO] Case reports: ${reportDirectory.pathname}\n`)
  const actor = await context.connectActor(`AQAa${suffix}`)
  const opponent = await context.connectActor(`AQAb${suffix}`)
  const evidence = context.report.adapt = {
    coverage: 'live level assignment contracts and explicitly listed activation cases',
    realClient: nativeEvidence ? { adaptations: [nativeEvidence.name], provenance: nativeEvidence.provenance } : 'not verified', completeness: { status: 'incomplete' }, catalog: [], adaptations: [],
    caseReportDirectory: reportDirectory.pathname, missingBehavior: matrix.map(entry => entry.name), unavailable: [], caseFailures: [],
  }
  let setup = false
  const session = createAdaptationSession(context, actor, opponent)
  const { sounds, particles, windowTrace, absentIntegrations, snapshot, learn } = session
  const stopInputs = session.stopInputs
  try {
    const joinedTick = (await snapshot()).chronos.serverTick
    await context.step('prepare ordinary adaptation players and validate live catalog', async () => {
      await commandAcrossWorlds(context, `/adaptqa setup ${actor.bot.username} ${opponent.bot.username}`, /^ADAPT_QA SETUP /, 60000)
      setup = true
      for (const player of [actor, opponent]) stopInputs.push(synchronizePlayerAttributes(player.bot))
      const initial = await snapshot()
      context.expect(!initial.operator, 'Adaptation actor is not an operator')
      assertSkillCoverage(initial.registered, initial.enabled)
      const catalog = await fixtureJson(context, '/adaptqa catalog c1', 'CATALOG c1')
      evidence.catalog = catalog.skills.flatMap(skill => skill.adaptations.map(adaptation => ({ ...adaptation, skill: skill.name })))
      const names = new Set(evidence.catalog.map(entry => entry.name))
      context.expect(names.size === evidence.catalog.length, 'No duplicate live adaptations')
      for (const entry of matrix) {
        const plan = contractPlan(entry.name, evidence.catalog.find(live => live.name === entry.name), versionCatalog.get(entry.name), minecraft)
        const listed = !caseNames || caseNames.includes(entry.name)
        if (!plan.run && plan.note) {
          notApplicable.add(entry.name)
          evidence.unavailable.push(entry.name)
          evidence.missingBehavior = evidence.missingBehavior.filter(name => name !== entry.name)
          if (listed) process.stderr.write(`[N/A] ${entry.name}: ${plan.note}\n`)
          continue
        }
        if (plan.note && listed) process.stderr.write(`[INFO] ${entry.name}: ${plan.note}\n`)
        if (!names.has(entry.name)) {
          context.expect(entry.availability.kind !== 'always', `Required adaptation missing: ${entry.name}`)
          evidence.unavailable.push(entry.name)
          const reason = entry.availability.kind === 'plugin' ? `needs the ${entry.availability.plugin} plugin, not installed on this server`
            : `needs engine feature ${entry.availability.feature}, which this server lacks`
          if (!caseNames || caseNames.includes(entry.name)) process.stderr.write(`[N/A] ${entry.name}: ${reason}\n`)
        }
      }
      for (const entry of evidence.catalog) {
        context.expect(matrix.some(expected => expected.name === entry.name && expected.skill === entry.skill), `Unexpected adaptation: ${entry.name}`)
        if (notApplicable.has(entry.name)) continue
        context.expect(entry.enabled && entry.maxLevel > 0, `Adaptation disabled or invalid: ${entry.name}`)
      }
    })
    const contracted = evidence.catalog.filter(entry => !notApplicable.has(entry.name))
    for (const entry of caseNames ? contracted.filter(entry => caseNames.includes(entry.name)) : contracted) {
      await context.step(`level assignment contract: ${entry.name}`, async () => {
        for (const level of new Set([1, entry.maxLevel, 0])) {
          await learn(entry.name, level)
          const state = await snapshot()
          context.expect(state.learned[entry.name] === level, `${entry.name} retains level ${level}`)
          context.expect(Object.entries(state.learned).every(([name, value]) => name === entry.name || value === 0), 'Only the selected adaptation is learned')
        }
      })
    }
    // Before 26.x a player who joined less than 60 ticks ago ignores every hit (ServerPlayer.spawnInvulnerableTime), so the
    // first combat case would see no damage; 26.x has no such window and passes straight through.
    await context.waitUntil(async () => (await snapshot()).chronos.serverTick > joinedTick + 60,
      { label: 'actors are past the join invulnerability window', timeoutMs: 20000, intervalMs: 250 })
    for (const entry of contracted) {
      if (nativeEvidence?.name === entry.name && (!caseNames || caseNames.includes(entry.name))) {
        await context.step(`native client activation: ${entry.name}`, async () => {
          evidence.adaptations.push(nativeEvidence)
          evidence.missingBehavior = evidence.missingBehavior.filter(name => name !== entry.name)
          await checkpoint(entry.name, { status: 'passed', ...nativeEvidence })
          process.stderr.write(`[PASS] ${entry.name} (native client, matching Adapt artifact)\n`)
        })
        continue
      }
      const testCase = behaviorCases.get(entry.name)
      const specification = matrix.find(candidate => candidate.name === entry.name)
      if (!testCase || (caseNames && !caseNames.includes(entry.name))) continue
      if (testCase.integration && absentIntegrations.has(testCase.integration)) {
        evidence.unavailable.push(entry.name)
        evidence.missingBehavior = evidence.missingBehavior.filter(name => name !== entry.name)
        process.stderr.write(`[N/A] ${entry.name}: ${absentIntegrations.get(testCase.integration)}\n`)
        continue
      }
      if (testCase.clientOnly) {
        evidence.unavailable.push(entry.name)
        evidence.missingBehavior = evidence.missingBehavior.filter(name => name !== entry.name)
        process.stderr.write(`[N/A] ${entry.name}: ${testCase.clientOnly}\n`)
        continue
      }
      let logStart
      try {
        await context.step(`activation: ${entry.name}`, async () => {
        logStart = await logPosition(join(context.report.server.directory, 'logs/latest.log'))
        evidence.currentCase = { name: entry.name, sounds, particles }
        windowTrace.entries.length = 0
        await session.awaitReadiness(evidence.currentCase)
        const record = (status, current) => checkpoint(entry.name, { status, ...current })
        const control = await runControlPhase(session, entry.name, testCase, { current: evidence.currentCase, checkpoint: record })
        const { result } = await runActivePhase(session, entry.name, entry.maxLevel, testCase, specification, control, { current: evidence.currentCase, checkpoint: record, logStart })
        evidence.adaptations.push(result)
        await checkpoint(entry.name, { status: 'passed', ...result })
        process.stderr.write(`[PASS] ${entry.name}\n`)
        delete evidence.currentCase
        evidence.missingBehavior = evidence.missingBehavior.filter(name => name !== entry.name)
        })
      } catch (error) {
        let runtime = evidence.currentCase?.runtime
        if (!runtime && logStart) {
          try { runtime = await errorsSince(logStart) } catch (logError) { runtime = { error: logError.message } }
        }
        evidence.caseFailures.push({ name: entry.name, error: error.message, runtime, readiness: evidence.currentCase?.readiness, unlearned: evidence.currentCase?.unlearned, active: evidence.currentCase?.active, inventory: actor.bot.inventory.items().map(item => ({ name: item.name, count: item.count, slot: item.slot })), lastPoll: evidence.currentCase?.lastPoll, polls: evidence.currentCase?.polls, windowPackets: [...windowTrace.entries], sounds: sounds.slice(0, 64), particles: particles.slice(0, 64) })
        await checkpoint(entry.name, { status: 'failed', ...evidence.caseFailures.at(-1) })
        process.stderr.write(`[FAIL] ${entry.name}: ${error.message}\n`)
        context.signal.throwIfAborted()
        actor.bot.clearControlStates()
        actor.bot.deactivateItem()
        await learn(entry.name, 0)
      }
    }
    let completenessError
    try {
      evidence.completeness = { status: 'passed', ...assertAdaptationEvidence(matrix, evidence.adaptations) }
      if (nativeEvidence) evidence.completeness.realClient = { status: 'partially-verified', adaptations: [nativeEvidence.name],
        provenance: nativeEvidence.provenance, scope: 'Native physics, sound playback, and attributed particle rendering for Rubber Soul only.' }
    } catch (error) {
      evidence.completeness = { status: 'incomplete', reason: error.message }
      completenessError = error
    }
    await checkpoint('summary', { status: evidence.caseFailures.length || requireComplete && completenessError ? 'failed' : 'passed', completeness: evidence.completeness, passed: evidence.adaptations.map(entry => entry.name), failed: evidence.caseFailures.map(entry => entry.name), missing: evidence.missingBehavior, unavailable: evidence.unavailable })
    context.expect(evidence.caseFailures.length === 0, `${evidence.caseFailures.length} adaptation cases failed`, evidence.caseFailures)
    if (requireComplete && completenessError) throw completenessError
  } finally {
    session.dispose()
    if (setup && !context.signal.aborted) await context.command('/adaptqa cleanup', /^ADAPT_QA CLEANUP$/, 15000)
  }
}

export default {
  name: 'adapt-all-adaptations',
  description: 'Exercise learning and available activation cases; fail if any adaptation lacks behavioral or feedback evidence.',
  async run(context) {
    await commandAcrossWorlds(context, '/iris create name=adapt_gameplay_iris type=native-terrain seed=78264193', /Successfully created your world/i, 180000)
    await runAdaptationSuite(context, { nativeClientReport: context.options.command })
  },
}
