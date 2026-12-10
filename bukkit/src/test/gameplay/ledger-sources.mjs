import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { pathToFileURL } from 'node:url'

const GAMEPLAY = 'bukkit/src/test/gameplay'
const JAVA_ROOTS = ['api/src/main/java', 'core/src/main/java', 'content/src/main/java']
const CONTENT = 'content/src/main/java/art/arcane/adapt/content'
const ENGINE = 'core/src/main/java/art/arcane/adapt/engine'
const PACK = 'core/src/main/java/art/arcane/adapt/pack'
const CLIENT = 'adapters/client-common/src/main/java/art/arcane/adapt/client'

/** Case module per ledger kind; null means the kind is proven outside ledger-run (real-client lane). */
export const KIND_MODULES = {
  adaptation: `${GAMEPLAY}/ledger-cases-adaptation.mjs`,
  perk: `${GAMEPLAY}/ledger-cases-masterwork.mjs`,
  'masterwork-bonus': `${GAMEPLAY}/ledger-cases-masterwork.mjs`,
  mastery: `${GAMEPLAY}/ledger-cases-masterwork.mjs`,
  capstone: `${GAMEPLAY}/ledger-cases-masterwork.mjs`,
  mutation: `${GAMEPLAY}/ledger-cases-mutation.mjs`,
  'mutation-upgrade': `${GAMEPLAY}/ledger-cases-mutation.mjs`,
  'item-interaction': `${GAMEPLAY}/ledger-item-followup.mjs`,
  exploit: `${GAMEPLAY}/ledger-cases-exploit.mjs`,
  race: `${GAMEPLAY}/ledger-cases-race.mjs`,
  ui: null,
}
export const UI_LANE = 'bukkit/src/test/client/ui/proof_lane.py'
export const RUNNER_FILES = [`${GAMEPLAY}/ledger-run.mjs`, `${GAMEPLAY}/ledger-qa.mjs`]

const XP = 'core/src/main/java/art/arcane/adapt/engine/xp'
const BUKKIT_EVENT = 'bukkit/src/main/java/art/arcane/adapt/bukkit/event'
const COMMAND = 'core/src/main/java/art/arcane/adapt/command'
const PAIRS = `${CONTENT}/mutation/pairs`
const MOD = 'adapters/mod-common/src/main/java/art/arcane/adapt/mod'

/** Production files each live exploit case exercises: the fixed code plus the content it drives. */
export const EXPLOIT_SOURCES = {
  'B-TEMP-BREAK': ['api/src/main/java/art/arcane/adapt/api/world/TemporaryBlocks.java', `${ENGINE}/protection/TemporaryBlockGuard.java`,
    `${ENGINE}/protection/ProtectionProbes.java`, `${ENGINE}/protection/ProtectionDispatch.java`, `${ENGINE}/adaptation/AdaptationHost.java`],
  'B-SPAWN-PROTECTION': ['bukkit/src/main/java/art/arcane/adapt/bukkit/feature/protection/BukkitProtectionHost.java',
    'bukkit/src/main/java/art/arcane/adapt/util/common/plugin/ProtectionEventProbe.java', `${CONTENT}/adaptation/pickaxe/PickaxeVeinminer.java`],
  'B-PROBE-MONITOR': ['bukkit/src/main/java/art/arcane/adapt/util/common/plugin/ProtectionEventProbe.java',
    'bukkit/src/main/java/art/arcane/adapt/bukkit/port/BukkitProtectionProbePort.java', `${ENGINE}/protection/ProtectionProbes.java`],
  'XK-4': [`${XP}/MobOrigin.java`, `${XP}/PlayerKillLedger.java`, `${CONTENT}/skill/SkillUnarmed.java`, `${CONTENT}/skill/SkillHunter.java`],
  'XK-5': [`${XP}/MobOrigin.java`, `${XP}/XpProvenanceListener.java`, `${BUKKIT_EVENT}/MobConversions.java`, `${BUKKIT_EVENT}/EntityGapTranslations.java`],
  'XK-6': [`${XP}/XpProvenance.java`, `${XP}/XpNovelty.java`, `${CONTENT}/skill/SkillPickaxes.java`],
  'XK-9': [`${XP}/CombatXp.java`, `${CONTENT}/skill/SkillBlocking.java`],
  '1b-06': [`${BUKKIT_EVENT}/EntityTranslations.java`, `${CONTENT}/mutation/pairs/architect/MasonryBolt.java`],
  'ST-4': [`${ENGINE}/gui/MutationGui.java`, 'core/src/main/java/art/arcane/adapt/client/server/ScreenActions.java'],
  'ST-5': [`${ENGINE}/gui/MasterworkBonuses.java`, 'core/src/main/java/art/arcane/adapt/client/server/ScreenActions.java'],
  'ST-8': [`${ENGINE}/attribute/AdaptAttributeService.java`],
  'ST-12': [`${COMMAND}/CommandDebug.java`],
  'ST-13': ['core/src/main/java/art/arcane/adapt/util/director/specialhandlers/NullablePlayerHandler.java', `${COMMAND}/CommandDebug.java`],
  'ST-14': [`${COMMAND}/CommandReset.java`, `${COMMAND}/ResetConfirmationTracker.java`],
  '1b-01': [`${PAIRS}/architect/MasonryBolt.java`, `${MOD}/registry/entity/AdaptThrownBlock.java`, `${MOD}/fidelity/projectile/ModThrown.java`],
  '1b-02': [`${PAIRS}/unarmed/EarthClap.java`, `${PAIRS}/excavation/UndercutTrunk.java`, `${PAIRS}/agility/KickedDirt.java`,
    `${MOD}/registry/entity/AdaptThrownBlock.java`, `${MOD}/fidelity/projectile/ModThrown.java`],
  'B-MOD-STAGED-DROPS': [`${MOD}/fidelity/world/ModBreakWavePort.java`, `${PAIRS}/tragoul/BoneDiggers.java`,
    `${PAIRS}/seaborne/ProspectorsTrident.java`, `${PAIRS}/seaborne/TridentSpade.java`],
  'ST-1': [`${MOD}/fidelity/motion/MotionValidation.java`, `${MOD}/fidelity/motion/ModMotionPort.java`,
    `${CONTENT}/adaptation/rift/RiftBlink.java`, `${CONTENT}/adaptation/rift/RiftBlinkKernel.java`],
  'ST-2': [`${CONTENT}/motion/MotionLedger.java`, `${MOD}/fidelity/motion/ModMotionPort.java`, `${CONTENT}/adaptation/rift/RiftBlink.java`,
    `${CONTENT}/adaptation/rift/RiftBlinkKernel.java`],
  'ST-3': ['core/src/main/java/art/arcane/adapt/client/link/ClientSessions.java', 'core/src/main/java/art/arcane/adapt/client/server/ClientUiService.java'],
  'P6-2': [`${ENGINE}/world/AdaptServer.java`, `${ENGINE}/world/AdaptPlayer.java`, `${MOD}/platform/entity/ModPlayerRef.java`],
  'DUR-01': [`${CONTENT}/adaptation/chronos/ChronosInstantRecall.java`],
  'DUR-02': [`${CONTENT}/adaptation/rift/RiftVoidSkin.java`, `${CONTENT}/adaptation/rift/RiftVoidEscape.java`],
  'DUR-03': [`${CONTENT}/adaptation/sword/SwordsWhetstoneRitual.java`],
  'DUR-04': [`${CONTENT}/adaptation/sword/SwordsCrimsonCyclone.java`],
  'DUR-05': [`${CONTENT}/adaptation/brewing/TonicRack.java`, `${CONTENT}/skill/SkillBrewing.java`],
  'DUR-06': [`${CONTENT}/adaptation/crafting/CraftingStations.java`, `${CONTENT}/adaptation/crafting/PortableStations.java`,
    `${CONTENT}/adaptation/unarmed/UnarmedShockwaveClap.java`, `${CONTENT}/adaptation/excavation/ExcavationEarthMover.java`],
  '1b-07': [`${PAIRS}/chronos/RewoundEarth.java`, `${PAIRS}/chronos/RewindAbility.java`],
  '1b-08': [`${PAIRS}/chronos/SecondThoughts.java`, `${PAIRS}/chronos/RewindAbility.java`],
  'XK-3': [`${CONTENT}/skill/SkillKinetics.java`, `${XP}/MobOrigin.java`],
  'XK-7': [`${CONTENT}/skill/SkillHerbalism.java`],
  'XK-8': [`${CONTENT}/skill/SkillHerbalism.java`],
  'XK-10': [`${CONTENT}/skill/SkillRift.java`],
  'DUR-07': [`${CONTENT}/adaptation/enchanting/EnchantingOfferReroll.java`],
  'DUR-08': [`${CONTENT}/adaptation/ranged/RangedArrowRecovery.java`],
  'DUR-09': [`${CONTENT}/adaptation/herbalism/ForagersTable.java`, `${CONTENT}/adaptation/herbalism/HerbalismHungryHippo.java`,
    `${CONTENT}/adaptation/herbalism/HerbalismHungerShield.java`],
  'DUR-10': [`${CONTENT}/adaptation/herbalism/HerbalismSeedSower.java`, `${CONTENT}/adaptation/herbalism/HerbalismSowing.java`],
  'DUR-11': [`${CONTENT}/adaptation/discovery/DiscoveryBetterMending.java`, `${CONTENT}/adaptation/discovery/XpMending.java`],
  'ST-7': [`${CONTENT}/adaptation/tragoul/TragoulDrain.java`, `${CONTENT}/adaptation/tragoul/TragoulHealing.java`, `${XP}/MobOrigin.java`],
  '1b-10': [`${PAIRS}/architect/BrambleThrow.java`, 'api/src/main/java/art/arcane/adapt/api/world/TemporaryBlocks.java'],
  '1b-11': [`${PAIRS}/taming/ReapingRide.java`],
  '1b-13': [`${CONTENT}/adaptation/herbalism/HerbalismCompostCascade.java`],
  '1b-14': [`${CONTENT}/adaptation/excavation/ExcavationDropToInventory.java`],
  'XK-11': [`${CONTENT}/skill/SkillRanged.java`],
  'XK-12': [`${PAIRS}/pickaxe/BackfillVein.java`, `${CONTENT}/skill/SkillNether.java`, `${XP}/XpProvenance.java`],
  'DUR-12': [`${CONTENT}/adaptation/pickaxe/PickaxeAutosmelt.java`],
  'ST-9': [`${CONTENT}/adaptation/chronos/ChronosRewind.java`, `${CONTENT}/adaptation/chronos/Backstep.java`],
  'ST-10': [`${CONTENT}/adaptation/stealth/StealthAssassinate.java`],
  'ST-11': [`${CONTENT}/adaptation/discovery/DiscoveryCartographerPulse.java`],
  'COST-CYCLONE': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/sword/SwordsCrimsonCyclone.java`],
  'COST-QUARRY-SENSE': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/pickaxe/PickaxeQuarrySense.java`],
  'COST-ROLL-LANDING': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/agility/AgilityRollLanding.java`],
  'COST-OFFER-REROLL': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/enchanting/EnchantingOfferReroll.java`],
  'COST-LAPIS-RETURN': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/enchanting/EnchantingLapisReturn.java`],
  'COST-TIME-BOTTLE': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/chronos/ChronosBottle.java`, `${CONTENT}/adaptation/chronos/ChronosTimeInABottle.java`],
  'COST-HUNTER-INVIS': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterInvis.java`],
  'COST-HUNTER-JUMP-BOOST': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterJumpBoost.java`],
  'COST-HUNTER-LUCK': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterLuck.java`],
  'COST-HUNTER-REGEN': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterRegen.java`],
  'COST-HUNTER-RESISTANCE': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterResistance.java`],
  'COST-HUNTER-SPEED': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterSpeed.java`],
  'COST-HUNTER-STRENGTH': ['api/src/main/java/art/arcane/adapt/api/content/Adaptation.java', `${CONTENT}/adaptation/hunter/HunterStrength.java`],
  '1a-01': [`${CONTENT}/adaptation/crafting/CraftingBackpacks.java`, `${CONTENT}/adaptation/unarmed/UnarmedDisarm.java`, `${CONTENT}/item/BackpackItem.java`],
  '1b-12': [`${CONTENT}/adaptation/unarmed/UnarmedDisarm.java`],
  '1a-02': [`${CONTENT}/adaptation/enchanting/EnchantingGrindstones.java`, `${CONTENT}/adaptation/enchanting/EnchantingGrindstoneRecovery.java`,
    `${PAIRS}/enchanting/EnchantingPairKit.java`],
  '1b-03': [`${PAIRS}/rift/RemoteCargo.java`],
  '1b-05': [`${PAIRS}/crafting/WorkshopGolems.java`, `${PAIRS}/golemancy/Golems.java`, `${CONTENT}/golem/GolemHomeChest.java`],
  'B-MANGROVE-DROPS': [`${PAIRS}/seaborne/MangroveDiver.java`, `${PAIRS}/seaborne/ReefBreaker.java`, `${PAIRS}/unarmed/RockBreaker.java`],
  'B-RUNNING-BRIDGE': [`${PAIRS}/agility/RunningBridge.java`, `${ENGINE}/protection/TemporaryBlockGuard.java`],
  'B-BUILDMEMORY-XP': [`${PAIRS}/architect/BuildMemory.java`],
  'B-BUILDMEMORY-CLAIM': [`${PAIRS}/architect/BuildMemory.java`],
  'B-CAKE-REFUND': [`${CONTENT}/adaptation/architect/ArchitectScaffolder.java`, `${CONTENT}/adaptation/architect/ArchitectDemolition.java`],
  'B-ELEVATOR-LINK': [`${CONTENT}/adaptation/architect/ArchitectElevator.java`],
  'B-HIGHSTEEL-HOLD': [`${CONTENT}/adaptation/architect/HighSteel.java`, `${CONTENT}/adaptation/architect/ArchitectTemporaryBlocks.java`,
    `${CONTENT}/skill/SkillArchitect.java`],
  'B-BONEBULWARK-PISTON': [`${PAIRS}/tragoul/BoneBulwark.java`, `${ENGINE}/protection/TemporaryBlockGuard.java`],
  'B-SNARING-WEB': [`${PAIRS}/unarmed/SnaringFinish.java`, `${ENGINE}/protection/TemporaryBlockGuard.java`],
  'B-STRIDER-GOTOGROUND-TEMPWALL': [`${PAIRS}/nether/StriderPaver.java`, `${PAIRS}/hunter/GoToGround.java`, `${PAIRS}/blocking/TempWall.java`,
    `${ENGINE}/protection/TemporaryBlockGuard.java`],
  'B-TRAPLIFT-SCULK': [`${PAIRS}/stealth/TrapLift.java`, `${PAIRS}/stealth/LiftedTraps.java`, `${PAIRS}/stealth/BurglarsPick.java`],
  ...Object.fromEntries(['XG-STAND-ORB', 'XG-STAND-BACKPACK', 'XG-STAND-CHISEL'].map(id => [id, [`${ENGINE}/item/AdaptItemGuard.java`,
    'bukkit/src/main/java/art/arcane/adapt/bukkit/event/EntityClickTranslations.java',
    'bukkit/src/main/java/art/arcane/adapt/bukkit/event/PlayerTranslations.java']])),
}

const posix = path => path.split(sep).join('/')

function walk(project, relativeDir, out, filter = () => true) {
  const absolute = join(project, relativeDir)
  for (const item of readdirSync(absolute, { withFileTypes: true })) {
    const child = `${relativeDir}/${item.name}`
    if (item.isDirectory()) walk(project, child, out, filter)
    else if (item.isFile() && filter(child)) out.push(child)
  }
  return out
}

/** Every file under a repo-relative directory; an absent directory stays in the list so its later creation changes the hash. */
export function expandDir(project, relativeDir) {
  const absolute = join(project, relativeDir)
  if (!existsSync(absolute) || !statSync(absolute).isDirectory()) return [relativeDir]
  return walk(project, relativeDir, [])
}

function topLevelFiles(project, relativeDir) {
  const absolute = join(project, relativeDir)
  if (!existsSync(absolute)) return [relativeDir]
  return readdirSync(absolute, { withFileTypes: true }).filter(item => item.isFile()).map(item => `${relativeDir}/${item.name}`)
}

const indexes = new Map()

/** Java source index of one checkout: class files by name, registered Id keys, skill classes and adaptation dirs. */
function indexOf(project) {
  if (indexes.has(project)) return indexes.get(project)
  const files = []
  for (const root of JAVA_ROOTS) if (existsSync(join(project, root))) walk(project, root, files, path => path.endsWith('.java'))
  const byClass = new Map()
  const declared = new Map()
  const text = new Map()
  for (const file of files) {
    const root = JAVA_ROOTS.find(prefix => file.startsWith(`${prefix}/`))
    byClass.set(file.slice(root.length + 1, -'.java'.length).replaceAll('/', '.'), file)
    const source = readFileSync(join(project, file), 'utf8')
    text.set(file, source)
    for (const match of source.matchAll(/static\s+final\s+Id\s+\w+\s*=\s*Id\.(adapt|of)\("([^"]+)"\)/g)) {
      const id = match[1] === 'adapt' ? `adapt:${match[2]}` : match[2]
      if (!declared.has(id)) declared.set(id, new Set())
      declared.get(id).add(file)
    }
  }
  const skillDir = `${CONTENT}/skill`
  const skillFiles = existsSync(join(project, skillDir)) ? readdirSync(join(project, skillDir)).filter(name => name.endsWith('.java')) : []
  const adaptationRoot = `${CONTENT}/adaptation`
  const adaptationDirs = existsSync(join(project, adaptationRoot))
    ? readdirSync(join(project, adaptationRoot), { withFileTypes: true }).filter(item => item.isDirectory()).map(item => item.name) : []
  const index = { files, byClass, declared, text, skillFiles, adaptationDirs, deps: new Map() }
  indexes.set(project, index)
  return index
}

const SKILL_ALIASES = { pickaxes: 'pickaxe' }
export const normalizeSkill = skill => SKILL_ALIASES[skill] ?? skill

/** content/.../skill/Skill<Name>.java and <Name>Declarations.java for a skill id (SkillPickaxes for pickaxe, SkillTragOul for tragoul). */
function skillSources(index, skill) {
  const names = new Set([skill, `${skill}s`, skill.replace(/s$/, '')])
  return index.skillFiles.filter(file => {
    const base = file.replace(/\.java$/, '').replace(/^Skill/, '').replace(/Declarations$/, '').toLowerCase()
    return names.has(base) && (file.startsWith('Skill') || file.endsWith('Declarations.java'))
  }).map(file => `${CONTENT}/skill/${file}`)
}

/** The adaptation dir of a skill: exact, singular/plural, then a unique 4-letter prefix (seaborne lives in seaborrne/). */
function adaptationDir(index, skill) {
  const dirs = index.adaptationDirs
  const found = dirs.find(dir => dir === skill) ?? dirs.find(dir => `${dir}s` === skill || dir === `${skill}s`)
    ?? (dirs.filter(dir => dir.slice(0, 4) === skill.slice(0, 4)).length === 1 ? dirs.find(dir => dir.slice(0, 4) === skill.slice(0, 4)) : undefined)
  return found && `${CONTENT}/adaptation/${found}`
}

/** Project classes a Java file imports, plus same-package classes it names. */
function directDependencies(index, file) {
  if (index.deps.has(file)) return index.deps.get(file)
  const source = index.text.get(file) ?? ''
  const found = new Set()
  for (const match of source.matchAll(/^import\s+(?:static\s+)?(art\.arcane\.adapt\.[\w.]+)\s*;/gm)) {
    const parts = match[1].split('.')
    while (parts.length > 3) {
      const candidate = index.byClass.get(parts.join('.'))
      if (candidate) { found.add(candidate); break }
      parts.pop()
    }
  }
  const directory = dirname(file)
  for (const sibling of index.files) {
    if (sibling === file || dirname(sibling) !== directory) continue
    const name = sibling.slice(directory.length + 1, -'.java'.length)
    if (new RegExp(`\\b${name}\\b`).test(source)) found.add(sibling)
  }
  const result = [...found]
  index.deps.set(file, result)
  return result
}

/** Shared api and engine code: an entry that only depends on it hashes the members it uses, as "path!member,member". */
const SHARED_ROOTS = ['api/src/main/java/', 'core/src/main/java/']

/**
 * Files plus their dependencies: followed transitively inside `localRoot`, one level outside it. A shared api or engine
 * class reached as a dependency counts only through the members the entry's own files name (see memberText).
 */
function withDependencies(index, roots, localRoot) {
  const result = new Set(roots)
  const queue = [...roots]
  while (queue.length) {
    const file = queue.shift()
    for (const dependency of directDependencies(index, file)) {
      if (result.has(dependency)) continue
      result.add(dependency)
      if (localRoot && dependency.startsWith(`${localRoot}/`)) queue.push(dependency)
    }
  }
  const shared = file => !roots.includes(file) && SHARED_ROOTS.some(root => file.startsWith(root))
  const words = new Set()
  for (const file of result) if (!shared(file)) for (const [word] of (index.text.get(file) ?? '').matchAll(/[A-Za-z_$][\w$]*/g)) words.add(word)
  return [...result].map(file => {
    if (!shared(file)) return file
    const members = javaMembers(index.text.get(file) ?? '')
    if (!members.length) return file
    const used = [...new Set(members.map(member => member.name))].filter(name => words.has(name)).sort()
    return `${file}!${used.join(',')}`
  })
}

const JAVA_MEMBER = /^[ \t]*(?:@[\w.]+(?:\([^)\n]*\))?\s+)*(?:(?:public|protected|private|static|final|default|abstract|synchronized|native|volatile|transient)\s+)*(?:<[^>\n]+>\s+)?[\w$.<>\[\]?, ]+?\s+([A-Za-z_$][\w$]*)\s*(\(|=|;)/gm
const JAVA_KEYWORDS = new Set(['return', 'new', 'throw', 'else', 'case', 'if', 'for', 'while', 'switch', 'catch', 'package', 'import'])

/** Index past the end of a Java member starting at {@code start}: its balanced body, or the ';' that ends it at depth 0. */
function memberEnd(text, start) {
  let depth = 0
  for (let index = start; index < text.length; index++) {
    const char = text[index]
    if (char === '/' && text[index + 1] === '/') { index = text.indexOf('\n', index); if (index < 0) return text.length; continue }
    if (char === '/' && text[index + 1] === '*') { index = text.indexOf('*/', index + 2); if (index < 0) return text.length; index++; continue }
    if (char === '"' || char === '\'') { for (index++; index < text.length && text[index] !== char; index++) if (text[index] === '\\') index++; continue }
    if (char === '(' || char === '[') depth++
    else if (char === ')' || char === ']') depth--
    else if (char === '{') { if (depth === 0) { const end = closeOf(text, index); return end < 0 ? text.length : end } depth++ }
    else if (char === '}') depth--
    else if (char === ';' && depth === 0) return index + 1
  }
  return text.length
}

/** Method and field declarations of a Java file: [{ name, start, end }]. */
function javaMembers(text) {
  const members = []
  for (const match of text.matchAll(JAVA_MEMBER)) {
    if (JAVA_KEYWORDS.has(match[1]) || /^\s*(?:return|throw|new)\b/.test(match[0])) continue
    members.push({ name: match[1], start: match.index, end: memberEnd(text, match.index) })
  }
  return members
}

/** The text of the named members of a Java file and every member those reach by name inside it, in file order. */
export function memberText(text, names) {
  const members = javaMembers(text)
  const included = new Set()
  const pending = [...names]
  while (pending.length) {
    const name = pending.pop()
    for (const member of members) {
      if (member.name !== name || included.has(member)) continue
      included.add(member)
      for (const [word] of text.slice(member.start, member.end).matchAll(/[A-Za-z_$][\w$]*/g)) if (word !== name) pending.push(word)
    }
  }
  return [...included].sort((a, b) => a.start - b.start).map(member => text.slice(member.start, member.end)).join('\n')
}

function declaredFiles(index, id) {
  return [...(index.declared.get(id) ?? [])]
}

function skillOf(entry) {
  const match = /^adapt:([a-z_]+)\//.exec(entry.id)
  return normalizeSkill(entry.skill && !entry.skill.includes('+') ? entry.skill : match?.[1] ?? '')
}

function adaptationSources(project, index, id, skill) {
  const dir = adaptationDir(index, skill)
  const files = declaredFiles(index, id)
  const base = files.length ? withDependencies(index, files, dir) : dir ? expandDir(project, dir) : [`${CONTENT}/adaptation/${skill}`]
  return [...base, ...skillSources(index, skill)]
}

/** The class a pair ability is registered with: register(registrar, "<lead>", "<partner>", AbilitySlot.<SLOT>, Class::new); null when not unique. */
function pairAbilityFile(index, lead, partner, slot) {
  if (!index.pairAbilities) {
    index.pairAbilities = new Map()
    const pattern = /register\(\s*\w+\s*,\s*"([a-z_]+)"\s*,\s*"([a-z_]+)"\s*,\s*AbilitySlot\.([A-Z]+)\s*,\s*([A-Za-z_]\w*)::new/g
    for (const file of index.files) {
      if (!file.includes('/mutation/')) continue
      for (const match of (index.text.get(file) ?? '').matchAll(pattern)) {
        const key = `${match[1]}|${match[2]}|${match[3].toLowerCase()}`
        const target = `${dirname(file)}/${match[4]}.java`
        const found = index.files.includes(target) ? target : null
        index.pairAbilities.set(key, index.pairAbilities.has(key) ? null : found)
      }
    }
  }
  return index.pairAbilities.get(`${lead}|${partner}|${slot}`) ?? null
}

/** Ids of a mutation line: adapt:mutated/<lead>/adapt/<partner>[/signature/<slot>]. */
export function mutationPair(id) {
  const [lead, , partner] = id.replace(/^adapt:mutated\//, '').split('/')
  return { lead, partner }
}

const stripMember = source => source.trim().replace(/^(.*?\.(?:java|kt|mjs|js|json|ya?ml|toml|py))(?::.*)?$/, '$1')

function itemSources(items, entry) {
  const list = Array.isArray(items) ? items : items?.items ?? []
  const item = list.find(candidate => candidate.id === entry.item)
  if (!item) return []
  const sources = [item.source, ...(item.interactions ?? []).map(interaction => interaction.source)]
  return sources.filter(Boolean).flatMap(source => String(source).split(';')).map(stripMember).filter(Boolean)
}

const UI_FLOWS = [
  [/hud|insight|toast/, [`${PACK}/hud`, `${CLIENT}/hud`, `${CLIENT}/insight`]],
  [/master|capstone/, [`${ENGINE}/masterwork`]],
  [/mutat/, [`${ENGINE}/mutation`]],
  [/menu/, [`${PACK}/menu`, `${ENGINE}/gui`]],
  [/learn|skill|upgrade|refund/, [`${ENGINE}/skill`, `${ENGINE}/adaptation`]],
  [/preference/, [`${ENGINE}/preference`]],
  [/recipe/, [`${ENGINE}/recipe`]],
  [/panel/, [`${CLIENT}/panel`]],
]

function uiSources(project, entry) {
  const dirs = [`${PACK}/screen`, `${CLIENT}/screen`]
  const versions = 'adapters/client-common/src/versions'
  if (existsSync(join(project, versions))) {
    for (const version of readdirSync(join(project, versions))) {
      const screen = `${versions}/${version}/main/java/art/arcane/adapt/client/screen`
      if (existsSync(join(project, screen))) dirs.push(screen)
    }
  }
  for (const [pattern, flowDirs] of UI_FLOWS) if (pattern.test(entry.id)) dirs.push(...flowDirs)
  const files = dirs.flatMap(dir => expandDir(project, dir))
  const scenario = /^demo:(ui\/[\w-]+)/.exec(entry.existing_scenario ?? '')?.[1] ?? `ui/${entry.id.replace(/^ui:/, '')}`
  files.push(`bukkit/src/test/demo/scenarios/${scenario}.json`)
  return files
}

/** Repo-relative production files whose content decides the outcome of a ledger entry. Deterministic and conservative. */
export function productionSources(entry, { project, items }) {
  const index = indexOf(project)
  const skill = skillOf(entry)
  // Lang text is not behaviour: no masterwork-side case asserts it, so it stays out of their hash.
  const masterwork = () => [...expandDir(project, `${ENGINE}/masterwork`), ...skillSources(index, skill)]
  switch (entry.kind) {
    case 'adaptation':
      return adaptationSources(project, index, entry.id, skill)
    case 'masterwork-bonus':
      return [...masterwork(), ...adaptationSources(project, index, entry.id.replace(/\/masterwork$/, ''), skill)]
    case 'perk': {
      const declared = declaredFiles(index, entry.id)
      return [...masterwork(), ...withDependencies(index, declared, adaptationDir(index, skill))]
    }
    case 'mastery':
    case 'capstone': {
      const dir = adaptationDir(index, skill)
      return [...masterwork(), ...(dir ? expandDir(project, dir) : []), ...(skill === 'golemancy' ? expandDir(project, `${CONTENT}/golem`) : [])]
    }
    case 'mutation': {
      const { lead, partner } = mutationPair(entry.id)
      const pairs = `${CONTENT}/mutation/pairs`
      const slot = /\/signature\/(first|second|third)$/.exec(entry.id)?.[1]
      const own = slot ? pairAbilityFile(index, lead, partner, slot) : null
      // The lead's and partner's adaptations stay registered on the line, and their handlers see every event of a signature case.
      const parents = slot ? [lead, partner].map(name => adaptationDir(index, normalizeSkill(name))).filter(Boolean).flatMap(dir => expandDir(project, dir)) : []
      // A pair ability hashes its own class and what it uses (inside the lead's pair package, one level outside it).
      if (own) return [...new Set([...withDependencies(index, [own], `${pairs}/${lead}`), ...parents])]
      return [...new Set([...expandDir(project, `${pairs}/${lead}`), ...expandDir(project, `${pairs}/${partner}`), ...topLevelFiles(project, pairs),
        ...expandDir(project, `${CONTENT}/mutation/signature`), ...expandDir(project, `${ENGINE}/mutation`), ...parents])]
    }
    case 'mutation-upgrade': {
      const id = entry.id.replace(/#.*$/, '')
      const dir = adaptationDir(index, skill)
      const declared = declaredFiles(index, id)
      const own = declared.length ? withDependencies(index, declared, dir) : expandDir(project, dir ? `${dir}/upgraded` : `${CONTENT}/adaptation/${skill}`)
      return [...own, ...expandDir(project, `${ENGINE}/mutation/upgrade`)]
    }
    case 'item-interaction':
      return itemSources(items, entry)
    case 'ui':
      return uiSources(project, entry)
    case 'exploit':
      return EXPLOIT_SOURCES[entry.id.replace(/^exploit:/, '')] ?? []
    case 'race':
      return RACE_SOURCES[entry.id] ?? []
    default:
      return []
  }
}

const BUKKIT_MENU = 'bukkit/src/main/java/art/arcane/adapt/bukkit/feature/menu'
const STORE_VIEW = [`${BUKKIT_MENU}/BukkitMenuHost.java`, `${BUKKIT_MENU}/BukkitStorageView.java`, `${CONTENT}/menu/StoreClaims.java`]
const CARGO = [`${PAIRS}/rift/RemoteCargo.java`, ...STORE_VIEW]
const SADDLEBAG = [`${PAIRS}/taming/SaddlebagPets.java`, `${PAIRS}/taming/PetSaddlebags.java`, ...STORE_VIEW]
const RIFT_VIEW = [`${CONTENT}/adaptation/rift/RiftAccess.java`, `${CONTENT}/adaptation/rift/RiftRemoteContainers.java`,
  `${CONTENT}/adaptation/rift/RiftAccessViewRegistry.java`]
const BACKPACK = [`${CONTENT}/adaptation/crafting/CraftingBackpacks.java`, `${CONTENT}/item/BackpackItem.java`]
const SHUTDOWN = ['core/src/main/java/art/arcane/adapt/AdaptCore.java', 'bukkit/src/main/java/art/arcane/adapt/bukkit/platform/schedule/BukkitScheduler.java']

/** Production files each store race check exercises (kind race): the store, its window host and the fixed race path. */
export const RACE_SOURCES = {
  'race:cargo-double-use': CARGO,
  'race:cargo-double-close': CARGO,
  'race:cargo-far-golem': CARGO,
  'race:saddlebag-double-close': SADDLEBAG,
  'race:saddlebag-reclick': SADDLEBAG,
  'race:saddlebag-far-pet': SADDLEBAG,
  'race:saddlebag-pet-gone': SADDLEBAG,
  'race:native-panel-over-store': [...CARGO, 'core/src/main/java/art/arcane/adapt/client/server/panel/ClientAwareMenuHost.java'],
  'race:rift-view-wither': RIFT_VIEW,
  'race:rift-view-burn': RIFT_VIEW,
  'race:rift-view-setblock': RIFT_VIEW,
  'race:backpack-click-move': BACKPACK,
  'race:backpack-click-clear': BACKPACK,
  'race:stop-cargo-open': [...CARGO, ...SHUTDOWN],
  'race:stop-saddlebag-open': [...SADDLEBAG, ...SHUTDOWN],
  'race:stop-backpack-slots-open': [...BACKPACK, `${BUKKIT_MENU}/BukkitMenuHost.java`, `${BUKKIT_MENU}/BukkitStorageView.java`, ...SHUTDOWN],
  'race:stop-backpack-bundle-open': [...BACKPACK, `${BUKKIT_MENU}/BukkitMenuHost.java`, `${BUKKIT_MENU}/BukkitStorageView.java`, ...SHUTDOWN],
}

const modules = new Map()

/** Imports a case module once; a module that does not exist yet (or fails to load) resolves to null. */
export async function loadCaseModule(project, relativePath) {
  const absolute = join(project, relativePath)
  if (!modules.has(absolute)) {
    modules.set(absolute, existsSync(absolute)
      ? import(pathToFileURL(absolute).href).catch(error => ({ loadError: error }))
      : Promise.resolve(null))
  }
  const loaded = await modules.get(absolute)
  return loaded && !loaded.loadError ? loaded : null
}

/** The text an entry's own case definition is keyed by inside shared case files. */
export function caseKey(entry) {
  const id = String(entry?.id ?? '')
  if (entry?.kind === 'item-interaction') return id.slice(id.lastIndexOf('#') + 1)
  if (entry?.kind === 'exploit') return id.replace(/^exploit:/, '')
  return id
}

/** The JSON value an entry owns in a case table: a key named {@code key} at any depth, or an array row named or id'd {@code key}. */
export function jsonRow(value, key, depth = 0) {
  if (value === null || typeof value !== 'object' || depth > 3) return undefined
  if (Array.isArray(value)) {
    const row = value.find(item => item && typeof item === 'object' && (item.name === key || item.id === key))
    if (row) return row
    for (const item of value) {
      const found = jsonRow(item, key, depth + 1)
      if (found !== undefined) return found
    }
    return undefined
  }
  if (Object.prototype.hasOwnProperty.call(value, key)) return value[key]
  for (const child of Object.values(value)) {
    const found = jsonRow(child, key, depth + 1)
    if (found !== undefined) return found
  }
  return undefined
}

/** Shared adaptation handler files: an entry hashes only its own handler there, as "path@key" (see handlerText). */
export const HANDLER_FILE = /(^|\/)adaptation-[a-z]+-actions\.mjs$/

const OPENERS = { '(': ')', '[': ']', '{': '}' }

/** Index just past the bracket that closes the opener at {@code start}, skipping strings and comments; -1 when unbalanced. */
function closeOf(text, start) {
  const stack = []
  for (let index = start; index < text.length; index++) {
    const char = text[index]
    if (char === '/' && text[index + 1] === '/') { index = text.indexOf('\n', index); if (index < 0) return -1; continue }
    if (char === '/' && text[index + 1] === '*') { index = text.indexOf('*/', index + 2); if (index < 0) return -1; index++; continue }
    if (char === '\'' || char === '"' || char === '`') {
      for (index++; index < text.length && text[index] !== char; index++) if (text[index] === '\\') index++
      continue
    }
    if (OPENERS[char]) stack.push(OPENERS[char])
    else if (char === ')' || char === ']' || char === '}') {
      if (stack.pop() !== char) return -1
      if (!stack.length) return index + 1
    }
  }
  return -1
}

const DECLARATION = /^(?:export\s+)?(?:async\s+)?(?:function\s*\*?\s*([A-Za-z_$][\w$]*)|(?:const|let|var|class)\s+([A-Za-z_$][\w$]*))/

function namedHandler(text, key) {
  if (!/^[A-Za-z_$][\w$]*$/.test(key)) return null
  const matches = [...text.matchAll(/^(?:(?:export )?(?:async )?function | +async )([A-Za-z_$][\w$]*)\(/gm)]
    .filter(match => match[1] === key)
  if (matches.length !== 1) return null
  const [match] = matches
  const parametersEnd = closeOf(text, match.index + match[0].length - 1)
  if (parametersEnd < 0) return null
  const bodyStart = parametersEnd + (text.slice(parametersEnd).match(/^\s*/)?.[0].length ?? 0)
  const end = text[bodyStart] === '{' ? closeOf(text, bodyStart) : -1
  return end < 0 ? null : { start: match.index, end }
}

/**
 * The text an entry owns in a shared handler file: its own handler (a case row or a named function) plus every
 * top-level declaration that row reaches by name, transitively, in file order. Null when the row cannot be isolated,
 * in which case the whole file is hashed as before.
 */
export function handlerText(text, key) {
  // The defining row is the one the key opens: ['key', ...], .set('key', ...) or { name: 'key', ... }; the only one, or the whole file is hashed.
  const definitions = []
  for (const token of [`'${key}'`, `"${key}"`, `\`${key}\``]) {
    for (let at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + 1)) {
      const opener = Math.max(text.lastIndexOf('[', at), text.lastIndexOf('{', at), text.lastIndexOf('(', at))
      if (opener < 0 || !/^\s*(name\s*:\s*)?$/.test(text.slice(opener + 1, at))) continue
      const lead = text.slice(text.lastIndexOf('\n', opener) + 1, opener)
      const row = text[opener] === '(' ? /\.set\s*$/.test(lead) : /^\s*$/.test(lead)
      if (row) definitions.push(opener)
    }
  }
  if (definitions.length > 1) return null
  const range = definitions.length === 1
    ? { start: definitions[0], end: closeOf(text, definitions[0]) }
    : namedHandler(text, key)
  if (!range || range.end < 0) return null
  const own = text.slice(range.start, range.end)
  const chunks = []
  const lines = text.split('\n')
  let offset = 0
  for (const line of lines) {
    const match = DECLARATION.exec(line)
    if (match) chunks.push({ name: match[1] ?? match[2], start: offset })
    offset += line.length + 1
  }
  chunks.forEach((chunk, index) => { chunk.end = index + 1 < chunks.length ? chunks[index + 1].start : text.length })
  const byName = new Map(chunks.filter(chunk => !(chunk.start <= range.start && range.start < chunk.end)).map(chunk => [chunk.name, chunk]))
  const included = new Set()
  const pending = [own]
  while (pending.length) {
    for (const [name] of pending.pop().matchAll(/[A-Za-z_$][\w$]*/g)) {
      const chunk = byName.get(name)
      if (chunk && !included.has(chunk)) { included.add(chunk); pending.push(text.slice(chunk.start, chunk.end)) }
    }
  }
  return [own, ...[...included].sort((a, b) => a.start - b.start).map(chunk => text.slice(chunk.start, chunk.end))].join('\n')
}

/**
 * The entry's own case pieces: a code file only when it names the entry's case key (shared harness modules are left
 * out, so a harness edit does not mark every pass stale), and from a JSON table only the entry's row, as "path#key".
 * In shared adaptation handler files only the entry's handler counts, as "path@key", so editing one id there stales only it.
 */
export function ownPieces(project, entry, files, key = caseKey(entry)) {
  const quoted = [`'${key}'`, `"${key}"`, `\`${key}\``]
  const pieces = []
  for (const file of files) {
    let text
    try { text = readFileSync(join(project, file), 'utf8') } catch { continue }
    if (file.endsWith('.json')) {
      let parsed
      try { parsed = JSON.parse(text) } catch { continue }
      if (jsonRow(parsed, key) !== undefined) pieces.push(`${file}#${key}`)
    } else if (quoted.some(token => text.includes(token))) {
      pieces.push(HANDLER_FILE.test(file) && handlerText(text, key) !== null ? `${file}@${key}` : file)
    }
  }
  return pieces
}

/** The file that plays the click inputs a scenario row can name ({ "verb": "click", "input": "stab" }); only rows that name one hash it. */
export const BEAT_INPUT_FILE = `${GAMEPLAY}/ledger-beat-inputs.mjs`

const MOUNTED_JUMP_FILES = [
  `${GAMEPLAY}/ledger-beats.mjs@runSteps`,
  `${GAMEPLAY}/player-input.mjs`,
  `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/AdaptGameplayFixture.java!demo,mountedJump`,
]
const MOUNTED_BOW_INPUT_FILE = `${GAMEPLAY}/ledger-mounted-bow.mjs`

function inputFiles(scenario) {
  const beats = [...(scenario?.prelude ?? []), ...(scenario?.beats ?? [])]
  const mountedBow = beat => beat?.verb === 'press' && beat.input === 'mountedBow'
  const inputs = new Set(beats.filter(beat => beat?.input !== undefined && !mountedBow(beat)).map(beat => beat.input))
  const files = beats.some(mountedBow) ? [MOUNTED_BOW_INPUT_FILE] : []
  if (inputs.delete('mountedJump')) files.push(...MOUNTED_JUMP_FILES)
  if (inputs.size) files.push(BEAT_INPUT_FILE)
  return files
}

const MASTERWORK_USE_BLOCK = `${GAMEPLAY}/ledger-masterwork-actions.mjs@useBlock`
const TIDE_BASIN = `${GAMEPLAY}/ledger-item-bespoke.mjs@tideBasin`
const UNDERLEVEL_USE = `${GAMEPLAY}/ledger-item-families.mjs@usesWithoutEffect`
const CONTROLLED_ITEM = `${GAMEPLAY}/ledger-item-controlled.mjs`

const CASE_DEPENDENCIES = {
  'ui:check:player-keys-native': ['bukkit/src/test/client/ui/proof_ui_cases_g5.py'],
  'adapt:brewing/tool/bandolier#band_cycle_keybind': ['bukkit/src/test/client/ui/proof_modded.py'],
  'adapt:backpack#slots#bp_supply_line': [`${CONTROLLED_ITEM}@supplyLine`],
  'adapt:backpack#bundle#bp_supply_line': [`${CONTROLLED_ITEM}@supplyLine`],
  'adapt:mutated/crafting/adapt/unarmed/hand_wraps#hw_punch': [`${CONTROLLED_ITEM}@handWraps`],
  'adapt:agility/tool/grappling_line#gl_right': [`${CONTROLLED_ITEM}@grappleCast`],
  'adapt:agility/tool/grappling_line#gl_release': [`${CONTROLLED_ITEM}@grappleTeleport`],
  'adapt:crafting/tool/prefab_crate#tool_underlevel': [`${CONTROLLED_ITEM}@prefabUnderlevel`],
  'adapt:architect/elevator#el_jump': [`${GAMEPLAY}/ledger-item-followup.mjs@rideElevator`],
  'adapt:architect/elevator#el_sneak': [`${GAMEPLAY}/ledger-item-followup.mjs@rideElevator`],
  'adapt:omni_tool#omni_pairs': [`${CONTROLLED_ITEM}@omniBinding`],
  'golemancy:node/<guard|collection|deposit|harvest|lumber|breaker|pasture|input|filter|fishing>#node_open': [`${GAMEPLAY}/ledger-item-followup.mjs@nodePanel`],
  'golemancy:dormant_golem (frost|copper|iron|bone)#dg_unhandled': [`${GAMEPLAY}/ledger-item-followup.mjs@dormantPlacement`],
  'adapt:bound_snowball#guard_place': [`${GAMEPLAY}/ledger-item-followup.mjs@nonBlockPlacement`],
  'golemancy:shattered_core#guard_place': [`${GAMEPLAY}/ledger-item-followup.mjs@nonBlockPlacement`],
  'adapt:ranged/tool/snare_arrow#sa_vanilla_flight': [`${GAMEPLAY}/ledger-item-ranged.mjs@flightCase`],
  'adapt:ranged/tool/ricochet_arrow#rc_vanilla_flight': [`${GAMEPLAY}/ledger-item-ranged.mjs@flightCase`,
    `${GAMEPLAY}/ledger-item-followup.mjs@traceRicochet`],
  'adapt:discovery/sixth_sense/masterwork': [`${GAMEPLAY}/ledger-masterwork-actions.mjs@senseAfterStagedVisit`],
  'adapt:mutated/agility/adapt/discovery/signature/first': [
    `${GAMEPLAY}/ledger-beats.mjs@runSteps`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/AdaptGameplayFixture.java!demo,onEnable`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/demo/BearingDashProof.java`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/demo/DemoStudio.java!bearingDash,bearingDashClick`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/demo/sets/StructureDiscoverySets.java!bearingDash,build,clear`,
  ],
  'adapt:mutated/crafting/adapt/agility/signature/second': [
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/demo/HurdleJumpProbe.java`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/AdaptGameplayFixture.java!onEnable,demo`,
    `${GAMEPLAY}/ledger-beats.mjs@createDriver`,
    `${GAMEPLAY}/ledger-beats.mjs@runScenario`,
  ],
  'crafting.production-line': [`${GAMEPLAY}/ledger-masterwork-actions.mjs@furnaceSplit`],
  'adapt:kinetics/heavy_frame/masterwork': [`${GAMEPLAY}/ledger-masterwork-actions.mjs@takeHit`],
  'adapt:tragoul/death_sense/masterwork': [
    `${GAMEPLAY}/ledger-masterwork-actions.mjs@deathSenseTarget`,
    `${GAMEPLAY}/ledger-masterwork-actions.mjs@deathSenseTrace`,
    `${GAMEPLAY}/ledger-masterwork-actions.mjs@peakView`,
  ],
  'adapt:mutated/agility/adapt/nether/signature/third': [
    `${GAMEPLAY}/ledger-beats.mjs@runSteps`,
    `${GAMEPLAY}/ledger-cases-mutation.mjs@proveAbility`,
    `${GAMEPLAY}/ledger-run.mjs@runLedger`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/AdaptGameplayFixture.java!demoCommand`,
    `${GAMEPLAY}/fixture/java/art/arcane/adapt/gameplay/demo/BlastRiderTrace.java`,
  ],
  'adapt:axe/chop/masterwork': [MASTERWORK_USE_BLOCK],
  'adapt:pickaxe/chisel/masterwork': [MASTERWORK_USE_BLOCK],
  'adapt:herbalism/tool/scarecrow#tool_underlevel': [UNDERLEVEL_USE],
  'adapt:rift/tool/anchor#tool_underlevel': [UNDERLEVEL_USE],
  'adapt:seaborne/tool/tide_shrine#ts_break': [`${GAMEPLAY}/ledger-item-bespoke.mjs@ts_break`, TIDE_BASIN],
  'adapt:seaborne/tool/tide_shrine#ts_explode': [`${GAMEPLAY}/ledger-item-extra.mjs@ts_explode`, TIDE_BASIN],
  'adapt:seaborne/tool/tide_shrine#ts_right_block': [`${GAMEPLAY}/ledger-item-bespoke.mjs@ts_right_block`, TIDE_BASIN],
}

/** Repo-relative case pieces that define this entry's case (see ownPieces). */
export async function caseSources(entry, { project }) {
  if (!(entry.kind in KIND_MODULES)) return []
  const modulePath = KIND_MODULES[entry.kind]
  const dependencies = CASE_DEPENDENCIES[entry.id] ?? []
  if (modulePath === null) return dependencies
  const module = await loadCaseModule(project, modulePath)
  let files = [modulePath]
  if (typeof module?.caseFiles === 'function') {
    try {
      files = [modulePath, ...module.caseFiles(entry)]
    } catch { files = [modulePath] }
  }
  if (entry.kind === 'mutation' || entry.kind === 'mutation-upgrade') {
    const beats = await loadCaseModule(project, `${GAMEPLAY}/ledger-beats.mjs`)
    const found = beats?.lookupScenario?.(project, entry)
    const scenario = found && !found.missing && found.path && found.reference?.key ? [`${found.path}#${found.reference.key}`] : []
    const inputs = scenario.length ? inputFiles(found.scenario) : []
    return [...scenario, ...inputs, ...ownPieces(project, entry, files.filter(file => !file.endsWith('.json'))), ...dependencies]
  }
  return [...ownPieces(project, entry, files), ...dependencies]
}

const unique = files => [...new Set(files.map(file => posix(file).replace(/^\.\//, '')))].sort()

export async function sources(entry, { project, items, ledger } = {}) {
  return {
    production: unique(productionSources(entry, { project, items, ledger })),
    cases: unique(await caseSources(entry, { project })),
  }
}

export const toRelative = (project, absolute) => posix(relative(project, absolute))
