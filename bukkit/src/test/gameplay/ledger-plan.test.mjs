import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { absenceTable, isModdedRow } from './ledger-absence.mjs'
import { codeHash, hashFiles, loadResults, multiPlatform, partition, remainingIds, select, shardKey, weight } from './ledger-plan.mjs'
import { mutationPair } from './ledger-sources.mjs'

function tempProject(files) {
  const root = mkdtempSync(join(tmpdir(), 'ledger-plan-'))
  for (const [path, content] of Object.entries(files)) {
    mkdirSync(join(root, path, '..'), { recursive: true })
    writeFileSync(join(root, path), content)
  }
  return root
}

const fixedSources = (production, cases) => async () => ({ production, cases })

test('hashFiles follows the contract byte layout in sorted path order', () => {
  const root = tempProject({ 'b.txt': 'two', 'a.txt': 'one' })
  try {
    const expected = createHash('sha256').update('a.txt\0').update('one').update('b.txt\0').update('two')
      .update('c.txt\0').update('<missing>').digest('hex')
    assert.equal(hashFiles(root, ['c.txt', 'b.txt', 'a.txt']), expected)
  } finally { rmSync(root, { recursive: true }) }
})

test('codeHash is stable and changes with content, path set or a file appearing', async () => {
  const root = tempProject({ 'src/A.java': 'class A {}', 'cases.mjs': 'export const kinds = []' })
  try {
    const entry = { id: 'x', kind: 'adaptation' }
    const sources = fixedSources(['src/A.java'], ['cases.mjs', 'missing.mjs'])
    const first = await codeHash(entry, { project: root, sources })
    assert.equal(await codeHash(entry, { project: root, sources }), first)
    assert.equal(await codeHash(entry, { project: root, sources: fixedSources(['src/A.java'], ['missing.mjs', 'cases.mjs']) }), first)
    writeFileSync(join(root, 'src/A.java'), 'class A { int x; }')
    const edited = await codeHash(entry, { project: root, sources })
    assert.notEqual(edited, first)
    writeFileSync(join(root, 'missing.mjs'), '')
    assert.notEqual(await codeHash(entry, { project: root, sources }), edited)
    assert.notEqual(await codeHash(entry, { project: root, sources: fixedSources(['src/A.java'], ['cases.mjs']) }), edited)
  } finally { rmSync(root, { recursive: true }) }
})

test('the Native Keys hash changes with its Python case without changing another UI case', async () => {
  const caseFile = 'bukkit/src/test/client/ui/proof_ui_cases_g5.py'
  const root = tempProject({ [caseFile]: 'def player_keys(): pass\n' })
  try {
    const keys = { id: 'ui:check:player-keys-native', kind: 'ui' }
    const settings = { id: 'ui:check:player-settings-native', kind: 'ui' }
    const [beforeKeys, beforeSettings] = await Promise.all([keys, settings].map(entry => codeHash(entry, { project: root })))
    writeFileSync(join(root, caseFile), 'def player_keys(): return True\n')
    assert.notEqual(await codeHash(keys, { project: root }), beforeKeys)
    assert.equal(await codeHash(settings, { project: root }), beforeSettings)
  } finally { rmSync(root, { recursive: true }) }
})

test('loadResults keeps the latest finishedAt per id and ignores tmp and torn files', () => {
  const root = tempProject({
    'r/run1-shard-1.json': JSON.stringify({ runId: 'run1', shard: 1, results: {
      a: { id: 'a', status: 'fail', code_hash: 'h1', finishedAt: '2026-12-01T00:00:00.000Z' },
      b: { id: 'b', status: 'pass', code_hash: 'h2', finishedAt: '2026-12-03T00:00:00.000Z' } } }),
    'r/run2-shard-2.json': JSON.stringify({ runId: 'run2', shard: 2, results: {
      a: { id: 'a', status: 'pass', code_hash: 'h1', finishedAt: '2026-12-02T00:00:00.000Z' },
      b: { id: 'b', status: 'fail', code_hash: 'h2', finishedAt: '2026-12-02T00:00:00.000Z' } } }),
    'r/run3-shard-1.json.123.tmp': JSON.stringify({ results: { a: { id: 'a', status: 'fail', finishedAt: '2027-01-01T00:00:00.000Z' } } }),
    'r/run4-shard-1.json': '{"runId":"run4","results":{"a":',
  })
  try {
    const merged = loadResults(join(root, 'r'))
    assert.equal(merged.get('a').status, 'pass')
    assert.equal(merged.get('b').status, 'pass')
    assert.equal(merged.size, 2)
    assert.equal(loadResults(join(root, 'absent')).size, 0)
  } finally { rmSync(root, { recursive: true }) }
})

test('loadResults keeps a client-lane strict pass over a later bot-lane result that is not a pass', () => {
  const control = { ran: true, setupOk: true, measure: 'm', positive: 1, negative: 0, differs: true }
  const at = day => `2026-12-0${day}T00:00:00.000Z`
  const root = tempProject({
    'r/2026-12-01T00-00-00Z-client.json': JSON.stringify({ runId: 'c1', shard: 'client', results: {
      kept: { id: 'kept', status: 'pass', code_hash: 'h', finishedAt: at(1), evidence: { control } },
      weak: { id: 'weak', status: 'pass', code_hash: 'h', finishedAt: at(1), evidence: {} },
      later: { id: 'later', status: 'pass', code_hash: 'h', finishedAt: at(1), evidence: { control } } } }),
    'r/2026-12-02T00-00-00Z-modded.json': JSON.stringify({ runId: 'm1', shard: 'modded', results: {
      mod: { id: 'mod', status: 'pass', code_hash: 'h', finishedAt: at(2), evidence: { control } } } }),
    'r/run9-shard-1.json': JSON.stringify({ runId: 'run9', shard: 1, results: {
      kept: { id: 'kept', status: 'fail', code_hash: 'h', finishedAt: at(3) },
      weak: { id: 'weak', status: 'fail', code_hash: 'h', finishedAt: at(3) },
      later: { id: 'later', status: 'fail', code_hash: 'h', finishedAt: at(3) },
      mod: { id: 'mod', status: 'blocked', code_hash: 'h', finishedAt: at(3) } } }),
    'r/run9-shard-2.json': JSON.stringify({ runId: 'run9', shard: 2, results: {
      bot: { id: 'bot', status: 'pass', code_hash: 'h', finishedAt: at(3) } } }),
    'r/2026-12-04T00-00-00Z-client.json': JSON.stringify({ runId: 'c2', shard: 'client', results: {
      later: { id: 'later', status: 'fail', code_hash: 'h', finishedAt: at(4) },
      bot: { id: 'bot', status: 'fail', code_hash: 'h', finishedAt: at(4) } } }),
  })
  try {
    const merged = loadResults(join(root, 'r'))
    assert.equal(merged.get('kept').status, 'pass')
    assert.equal(merged.get('mod').status, 'pass')
    assert.equal(merged.get('weak').status, 'fail')
    assert.equal(merged.get('later').status, 'fail')
    assert.equal(merged.get('bot').status, 'fail')
  } finally { rmSync(root, { recursive: true }) }
})

const ledger = new Map([
  ['p', { id: 'p', kind: 'adaptation', skill: 'agility' }],
  ['c', { id: 'c', kind: 'adaptation', skill: 'agility' }],
  ['f', { id: 'f', kind: 'perk', skill: 'axes' }],
  ['b', { id: 'b', kind: 'capstone', skill: 'axes' }],
  ['n', { id: 'n', kind: 'mastery', skill: 'axes' }],
  ['u', { id: 'u', kind: 'mutation', skill: 'axes+swords' }],
  ['s', { id: 's', kind: 'mutation', skill: 'axes+swords' }],
])
const control = { ran: true, setupOk: true, measure: 'dash', differs: true, positive: 10, negative: 0 }
const results = new Map([
  ['p', { status: 'pass', code_hash: 'hp', evidence: { control } }],
  ['c', { status: 'pass', code_hash: 'old', evidence: { control } }],
  ['u', { status: 'pass', code_hash: 'hu', evidence: { observed: 1 } }],
  ['s', { status: 'pass', code_hash: 'hs', evidence: { control: { ...control, setupOk: false } } }],
  ['f', { status: 'fail', code_hash: 'hf' }],
  ['b', { status: 'blocked', code_hash: 'hb' }],
])
const hashes = new Map([['p', 'hp'], ['c', 'hc'], ['f', 'hf'], ['b', 'hb'], ['n', 'hn'], ['u', 'hu'], ['s', 'hs']])

test('select skips only controlled passes with an unchanged hash', () => {
  const { run, skipped } = select({ ledger, results, hashes })
  assert.deepEqual(run, ['c', 'f', 'b', 'n', 'u', 's'])
  assert.deepEqual(skipped, [{ id: 'p', reason: 'pass, code unchanged' }])
})

test('select --only-failed keeps fail, blocked and passes without a differing control', () => {
  const { run, skipped } = select({ ledger, results, hashes, onlyFailed: true })
  assert.deepEqual(run, ['f', 'b', 'u', 's'])
  assert.deepEqual(skipped.map(item => item.id), ['p', 'c', 'n'])
})

test('select --ids narrows the candidates and still applies the skip rule', () => {
  const { run, skipped } = select({ ledger, results, hashes, ids: ['f', 'p', 'zz'] })
  assert.deepEqual(run, ['f'])
  assert.deepEqual(skipped, [{ id: 'p', reason: 'pass, code unchanged' }, { id: 'zz', reason: 'not in ledger' }])
})

test('shardKey for every kind', () => {
  assert.equal(shardKey({ id: 'adapt:agility/air_dash', kind: 'adaptation', skill: 'agility' }), 'skill:agility')
  assert.equal(shardKey({ id: 'adapt:agility/armor_up/masterwork', kind: 'masterwork-bonus', skill: 'agility' }), 'skill:agility')
  assert.equal(shardKey({ id: 'adapt:agility/masterwork_perk', kind: 'perk', skill: 'agility' }), 'skill:agility')
  assert.equal(shardKey({ id: 'pickaxes.borer', kind: 'mastery', skill: 'pickaxes' }), 'skill:pickaxe')
  assert.equal(shardKey({ id: 'axes.capstone', kind: 'capstone', skill: 'axes' }), 'skill:axes')
  assert.equal(shardKey({ id: 'adapt:mutated/rift/adapt/agility', kind: 'mutation', skill: 'rift+agility' }), 'skill:rift')
  assert.equal(shardKey({ id: 'adapt:mutated/rift/adapt/agility/signature/first', kind: 'mutation', skill: 'rift' }), 'skill:rift')
  assert.equal(shardKey({ id: 'adapt:architect/upgrade/skyhook#overcharge', kind: 'mutation-upgrade', skill: 'architect' }), 'skill:architect')
  assert.equal(shardKey({ id: 'adapt:experience_orb#orb_right_click', kind: 'item-interaction', skill: null, item: 'adapt:experience_orb' }), 'item:adapt:experience_orb')
  assert.equal(shardKey({ id: 'ui:learn', kind: 'ui', skill: null }), 'ui:learn')
  assert.deepEqual(mutationPair('adapt:mutated/rift/adapt/agility/signature/first'), { lead: 'rift', partner: 'agility' })
})

test('partition is exact, keeps each key on one shard and balances greedy by weight', () => {
  const entries = []
  const skills = ['agility', 'axes', 'rift', 'taming', 'hunter', 'nether']
  skills.forEach((skill, index) => {
    for (let n = 0; n < 10 + index * 3; n++) entries.push({ id: `adapt:${skill}/a${n}`, kind: 'adaptation', skill })
    for (let n = 0; n < 4; n++) entries.push({ id: `adapt:mutated/${skill}/adapt/x${n}/signature/first`, kind: 'mutation', skill })
  })
  for (let n = 0; n < 5; n++) entries.push({ id: `adapt:orb#i${n}`, kind: 'item-interaction', skill: null, item: 'adapt:orb' })
  const map = new Map(entries.map(entry => [entry.id, entry]))
  const ids = entries.map(entry => entry.id)
  const shards = partition(ids, 3, map)
  const all = shards.flatMap(shard => shard.ids)
  assert.equal(all.length, ids.length)
  assert.deepEqual(new Set(all), new Set(ids))
  for (const key of new Set(entries.map(shardKey))) {
    assert.equal(shards.filter(shard => shard.ids.some(id => shardKey(map.get(id)) === key)).length, 1, key)
  }
  for (const shard of shards) assert.equal(shard.weight, shard.ids.reduce((sum, id) => sum + weight(map.get(id)), 0))
  const weights = shards.map(shard => shard.weight)
  const largestKey = Math.max(...[...new Set(entries.map(shardKey))].map(key => entries.filter(entry => shardKey(entry) === key).reduce((sum, entry) => sum + weight(entry), 0)))
  assert.ok(Math.max(...weights) - Math.min(...weights) <= largestKey)
  assert.deepEqual(partition(['adapt:agility/a0'], 2, map).map(shard => shard.ids.length), [1, 0])
  assert.throws(() => partition(['nope'], 1, map), /Unknown ledger id/)
})

test('weights rank mutation abilities above items above the rest', () => {
  const ability = weight({ id: 'adapt:mutated/a/adapt/b/signature/first', kind: 'mutation' })
  const item = weight({ id: 'adapt:orb#x', kind: 'item-interaction' })
  const other = weight({ id: 'adapt:a/b', kind: 'adaptation' })
  assert.ok(ability > item && item > other)
})

test('sources resolve against the real layout', async () => {
  const { sources } = await import('./ledger-sources.mjs')
  const { PROJECT } = await import('./ledger-plan.mjs')
  const content = 'content/src/main/java/art/arcane/adapt/content'
  const adaptation = await sources({ id: 'adapt:agility/air_dash', kind: 'adaptation', skill: 'agility' }, { project: PROJECT })
  assert.ok(adaptation.production.includes(`${content}/adaptation/agility/AgilityAirDash.java`))
  assert.ok(adaptation.production.includes(`${content}/skill/SkillAgility.java`))
  assert.ok(!adaptation.cases.includes('bukkit/src/test/gameplay/ledger-run.mjs') && !adaptation.cases.includes('bukkit/src/test/gameplay/ledger-qa.mjs'))
  assert.ok(adaptation.cases.includes('bukkit/src/test/gameplay/adaptation-matrix.json#adapt:agility/air_dash'))
  assert.ok(!adaptation.cases.includes('bukkit/src/test/gameplay/all-adaptations.mjs'))
  const mutation = await sources({ id: 'adapt:mutated/rift/adapt/agility/signature/first', kind: 'mutation', skill: 'rift' }, { project: PROJECT })
  assert.ok(mutation.production.some(file => file.startsWith(`${content}/mutation/pairs/rift/`)))
  assert.ok(!mutation.production.some(file => file.startsWith(`${content}/mutation/pairs/agility/`)), 'a pair ability hashes its own class, not the partner package')
  const pair = await sources({ id: 'adapt:mutated/rift/adapt/agility', kind: 'mutation', skill: 'rift' }, { project: PROJECT })
  assert.ok(pair.production.some(file => file.startsWith(`${content}/mutation/pairs/agility/`)))
  assert.ok(pair.production.some(file => file.startsWith('core/src/main/java/art/arcane/adapt/engine/mutation/')))
  const items = { items: [{ id: 'adapt:orb', source: 'core/A.java', interactions: [{ source: 'core/B.java:on(Event)/use' }, { source: 'core/C.java;core/D.java' }] }] }
  const item = await sources({ id: 'adapt:orb#x', kind: 'item-interaction', item: 'adapt:orb' }, { project: PROJECT, items })
  assert.deepEqual(item.production, ['core/A.java', 'core/B.java', 'core/C.java', 'core/D.java'])
  assert.ok(!item.cases.includes('bukkit/src/test/gameplay/ledger-item-actions.mjs'))
})

test('a signature id hashes the lead and partner adaptation dirs whole; a pair id does not', async () => {
  const { sources, expandDir } = await import('./ledger-sources.mjs')
  const { PROJECT } = await import('./ledger-plan.mjs')
  const content = 'content/src/main/java/art/arcane/adapt/content'
  const signature = await sources({ id: 'adapt:mutated/axes/adapt/crafting/signature/second', kind: 'mutation', skill: 'axes' }, { project: PROJECT })
  for (const dir of [`${content}/adaptation/axe`, `${content}/adaptation/crafting`]) {
    const files = expandDir(PROJECT, dir)
    assert.ok(files.length > 0, dir)
    for (const file of files) assert.ok(signature.production.includes(file), `${file} in the signature hash`)
  }
  assert.equal(new Set(signature.production).size, signature.production.length, 'no file listed twice')
  const pair = await sources({ id: 'adapt:mutated/axes/adapt/crafting', kind: 'mutation', skill: 'axes' }, { project: PROJECT })
  assert.ok(!pair.production.some(file => file.startsWith(`${content}/adaptation/`)), 'the pair-level rule is unchanged')
})

test('a case table row hashes only that row', async () => {
  const { mkdtempSync, writeFileSync } = await import('node:fs')
  const { tmpdir } = await import('node:os')
  const dir = mkdtempSync(join(tmpdir(), 'ledger-row-'))
  writeFileSync(join(dir, 't.json'), JSON.stringify({ mastery: { a: { x: 1 }, b: { x: 2 } } }))
  const before = hashFiles(dir, ['t.json#a'])
  writeFileSync(join(dir, 't.json'), JSON.stringify({ mastery: { a: { x: 1 }, b: { x: 3 } } }))
  assert.equal(hashFiles(dir, ['t.json#a']), before)
  writeFileSync(join(dir, 't.json'), JSON.stringify({ mastery: { a: { x: 9 }, b: { x: 3 } } }))
  assert.notEqual(hashFiles(dir, ['t.json#a']), before)
})

test('a shared handler file hashes only the id\'s own handler and the helpers it reaches', () => {
  const dir = mkdtempSync(join(tmpdir(), 'ledger-handler-'))
  const write = (aBody, bBody, helper, unused) => writeFileSync(join(dir, 'adaptation-x-actions.mjs'), [
    `function helper() { return ${helper} }`,
    `function unused() { return ${unused} }`,
    'export const cases = new Map([',
    `    ['adapt:x/a', { trigger: () => helper(), quantity: () => '${aBody}' /* ] } */ }],`,
    `    ['adapt:x/b', { trigger: () => unused(), quantity: () => "${bBody}" }],`,
    '])',
  ].join('\n'))
  write('one', 'two', 1, 1)
  const before = hashFiles(dir, ['adaptation-x-actions.mjs@adapt:x/a'])
  write('one', 'changed', 1, 2)
  assert.equal(hashFiles(dir, ['adaptation-x-actions.mjs@adapt:x/a']), before, 'another id and a helper it does not reach leave the hash alone')
  write('one', 'changed', 3, 2)
  assert.notEqual(hashFiles(dir, ['adaptation-x-actions.mjs@adapt:x/a']), before, 'a helper the handler calls moves the hash')
  write('edited', 'two', 1, 1)
  assert.notEqual(hashFiles(dir, ['adaptation-x-actions.mjs@adapt:x/a']), before, 'the own handler moves the hash')
  rmSync(dir, { recursive: true, force: true })
})

test('Tide Shrine case hashes follow the basin and only their own route', async () => {
  const { caseSources } = await import('./ledger-sources.mjs')
  const { PROJECT } = await import('./ledger-plan.mjs')
  const bespoke = 'bukkit/src/test/gameplay/ledger-item-bespoke.mjs'
  const extra = 'bukkit/src/test/gameplay/ledger-item-extra.mjs'
  const originals = Object.fromEntries([bespoke, extra].map(file => [file, readFileSync(join(PROJECT, file), 'utf8')]))
  const interactions = ['ts_break', 'ts_explode', 'ts_right_block']
  const pieces = await Promise.all(interactions.map(interaction => caseSources({
    id: `adapt:seaborne/tool/tide_shrine#${interaction}`, kind: 'item-interaction',
  }, { project: PROJECT })))
  const root = tempProject(originals)
  try {
    const hashes = () => pieces.map(files => hashFiles(root, files))
    const original = hashes()
    const edit = (file, from, to) => {
      assert.ok(originals[file].includes(from))
      writeFileSync(join(root, file), originals[file].replace(from, to))
    }
    const moved = () => hashes().map((hash, index) => hash !== original[index])
    edit(bespoke, "await fill(env, [2, 0, -1], [4, 1, 1], 'minecraft:glass')", "await fill(env, [2, 0, -1], [4, 1, 1], 'minecraft:stone')")
    assert.deepEqual(moved(), [true, true, true], 'each route depends on the shared basin')
    edit(bespoke, 'breaking the shrine drops no sea lantern loot', 'edited break assertion')
    assert.deepEqual(moved(), [true, false, false])
    edit(bespoke, 'it cost exactly one nautilus shell', 'edited placement assertion')
    assert.deepEqual(moved(), [false, false, true])
    writeFileSync(join(root, bespoke), originals[bespoke])
    edit(extra, 'Explosions spare any recorded shrine whoever set it', 'unrelated route comment')
    assert.deepEqual(moved(), [false, false, false])
    edit(extra, 'the explosion left the shrine block standing', 'edited explosion assertion')
    assert.deepEqual(moved(), [false, true, false])
  } finally { rmSync(root, { recursive: true, force: true }) }
})

test('a shared Java class hashes only the members an entry names and what they reach', () => {
  const dir = mkdtempSync(join(tmpdir(), 'ledger-member-'))
  const write = (used, unused) => writeFileSync(join(dir, 'Shared.java'), [
    'public final class Shared {',
    '  private static final int LIMIT = 3;',
    `  public static int used(int x) { return helper(x) + ${used}; }`,
    '  private static int helper(int x) { return Math.min(x, LIMIT); }',
    `  public static int unused() { return ${unused}; }`,
    '  void declared(int ticks);',
    '}',
  ].join('\n'))
  write(1, 1)
  const before = hashFiles(dir, ['Shared.java!used'])
  write(1, 2)
  assert.equal(hashFiles(dir, ['Shared.java!used']), before, 'an unnamed member leaves the hash alone')
  write(5, 2)
  assert.notEqual(hashFiles(dir, ['Shared.java!used']), before, 'the named member moves the hash')
  writeFileSync(join(dir, 'Shared.java'), readFileSync(join(dir, 'Shared.java'), 'utf8').replace('LIMIT = 3', 'LIMIT = 4'))
  const reached = hashFiles(dir, ['Shared.java!used'])
  write(5, 2)
  assert.notEqual(reached, hashFiles(dir, ['Shared.java!used']), 'a field the member reaches moves the hash')
  rmSync(dir, { recursive: true, force: true })
})

test('remainingIds keeps ids without a result, in order', () => {
  assert.deepEqual(remainingIds(['a', 'b', 'c'], { b: { status: 'fail' } }), ['a', 'c'])
  assert.deepEqual(remainingIds(['a'], undefined), ['a'])
})

const lanePass = (platform, lane, hash = 'h') => ({ status: 'pass', code_hash: hash, platform, lane, evidence: { control }, finishedAt: '2026-12-06T01:00:00.000Z' })
const laneLedger = new Map([
  ['race:a', { id: 'race:a', kind: 'race', harness: 'real-client', platforms: ['paper', 'folia'] }],
  ['race:solo', { id: 'race:solo', kind: 'race', harness: 'real-client', platforms: ['paper'] }],
  ['adapt:backpack#slots#bp_supply_line', { id: 'adapt:backpack#slots#bp_supply_line', kind: 'item-interaction', harness: 'mineflayer' }],
  ['absent:golem/x@1.21.1', { id: 'absent:golem/x@1.21.1', kind: 'mastery', harness: 'modded' }],
  ['adapt:a', { id: 'adapt:a', kind: 'adaptation', harness: 'mineflayer' }],
])

test('multiPlatform names the platforms and lanes an id needs, and only for ids that need several', () => {
  assert.deepEqual(multiPlatform(laneLedger.get('race:a')), { rule: 'ledger-platforms', lanes: [{ lane: 'client', platform: 'paper' }, { lane: 'client', platform: 'folia' }] })
  assert.equal(multiPlatform(laneLedger.get('race:solo')), null)
  assert.equal(multiPlatform(laneLedger.get('adapt:a')), null)
  assert.deepEqual(multiPlatform(laneLedger.get('adapt:backpack#slots#bp_supply_line')).lanes.map(item => item.platform), ['paper', 'spigot'])
  assert.deepEqual(multiPlatform(laneLedger.get('absent:golem/x@1.21.1')).lanes.map(item => item.lane), ['modded', 'bot'])
})

test('modded-owned absence rows keep the Fabric run and stay out of Paper plans', () => {
  const ids = Object.entries(absenceTable()).filter(([, row]) => isModdedRow(row)).map(([id]) => id)
  assert.equal(ids.length, 6)
  const ledger = new Map(ids.map(id => [id, { id, kind: 'mastery', harness: 'modded' }]))
  const hashes = new Map(ids.map(id => [id, 'h']))
  const stale = new Map(ids.map(id => [id, lanePass('fabric', 'modded', 'old')]))
  for (const id of ids) assert.equal(multiPlatform(ledger.get(id)), null, id)
  const paper = select({ ledger, ids, current: { platform: 'paper', lane: 'bot' } })
  assert.deepEqual(paper.run, [])
  assert.deepEqual(paper.skipped, ids.map(id => ({ id, reason: 'absence case belongs to the modded lane' })))
  const current = { platform: 'fabric', lane: 'modded' }
  assert.deepEqual(select({ ledger, ids, current, hashes, results: stale }).run, ids)
  const fresh = new Map(ids.map(id => [id, lanePass('fabric', 'modded')]))
  assert.deepEqual(select({ ledger, ids, current, hashes, results: fresh }).run, [])
})

test('Mixed Splash merchant coverage still needs Paper after a strict Fabric pass', () => {
  const id = 'adapt:mixed_splash#guard_villager_trade'
  const entry = { id, kind: 'item-interaction', harness: 'modded' }
  const fabric = lanePass('fabric', 'modded')
  assert.deepEqual(multiPlatform(entry)?.lanes, [
    { lane: 'modded', platform: null }, { lane: 'bot', platform: 'paper' },
  ])
  assert.deepEqual(select({
    ledger: [entry], hashes: new Map([[id, 'h']]), results: new Map([[id, fabric]]),
    lanes: new Map([[id, new Map([['fabric/modded', fabric]])]]), current: { platform: 'paper', lane: 'bot' },
  }).run, [id])
})

test('select credits a multi-platform id only to the platform and lane its pass ran on', () => {
  const ids = ['race:a', 'race:solo', 'adapt:backpack#slots#bp_supply_line', 'adapt:a']
  const hashed = new Map(ids.map(id => [id, 'h']))
  const merged = new Map(ids.map(id => [id, lanePass('paper', id.startsWith('race') ? 'client' : 'bot')]))
  const lanes = new Map(ids.map(id => [id, new Map([[`paper/${merged.get(id).lane}`, merged.get(id)]])]))
  const folia = select({ ledger: laneLedger, results: merged, hashes: hashed, ids, current: { platform: 'folia', lane: 'client' }, lanes })
  assert.deepEqual(folia.run, ['race:a', 'adapt:backpack#slots#bp_supply_line'])
  assert.deepEqual(folia.skipped.map(item => item.id), ['race:solo', 'adapt:a'])
  const paper = select({ ledger: laneLedger, results: merged, hashes: hashed, ids, current: { platform: 'paper', lane: 'client' }, lanes })
  assert.deepEqual(paper.run, ['adapt:backpack#slots#bp_supply_line'])
  const legacy = select({ ledger: laneLedger, results: merged, hashes: hashed, ids, lanes })
  assert.deepEqual(legacy.run, [])
})

test('select re-runs a multi-platform id whose same-platform pass has an old hash or no control', () => {
  const ledgerOne = new Map([['race:a', laneLedger.get('race:a')]])
  const old = lanePass('folia', 'client', 'old')
  const lanes = new Map([['race:a', new Map([['folia/client', old]])]])
  const current = { platform: 'folia', lane: 'client' }
  assert.deepEqual(select({ ledger: ledgerOne, results: new Map([['race:a', old]]), hashes: new Map([['race:a', 'new']]), current, lanes }).run, ['race:a'])
  const bare = { ...lanePass('folia', 'client'), evidence: {} }
  assert.deepEqual(select({ ledger: ledgerOne, results: new Map([['race:a', bare]]), hashes: new Map([['race:a', 'h']]), current, lanes: new Map([['race:a', new Map([['folia/client', bare]])]]) }).run, ['race:a'])
})

test('a result with no recorded platform stands only where the id needs one platform on that lane', () => {
  const unrecorded = { ...lanePass(null, 'bot') }
  delete unrecorded.platform
  const lanes = id => new Map([[id, new Map([['?/bot', { ...unrecorded, lane: 'bot', platform: null }]])]])
  const hashed = id => new Map([[id, 'h']])
  const absent = 'absent:golem/x@1.21.1'
  assert.deepEqual(select({ ledger: laneLedger, results: new Map([[absent, unrecorded]]), hashes: hashed(absent), ids: [absent], current: { platform: 'paper', lane: 'bot' }, lanes: lanes(absent) }).run, [])
  const supply = 'adapt:backpack#slots#bp_supply_line'
  assert.deepEqual(select({ ledger: laneLedger, results: new Map([[supply, unrecorded]]), hashes: hashed(supply), ids: [supply], current: { platform: 'paper', lane: 'bot' }, lanes: lanes(supply) }).run, [supply])
})

test('loadResults keeps the latest result per platform and lane beside the merged latest', () => {
  const root = tempProject({
    'r/a-shard-1.json': JSON.stringify({ runId: 'a', shard: 1, results: { x: { status: 'pass', platform: 'paper', lane: 'bot', finishedAt: '2026-12-06T01:00:00.000Z' } } }),
    'r/b-shard-1.json': JSON.stringify({ runId: 'b', shard: 1, results: { x: { status: 'fail', platform: 'folia', lane: 'bot', finishedAt: '2026-12-06T02:00:00.000Z' } } }),
    'r/c-client.json': JSON.stringify({ runId: 'c', shard: 'client', results: { x: { status: 'pass', finishedAt: '2026-12-06T00:30:00.000Z' } } }),
  })
  try {
    const lanes = new Map()
    const merged = loadResults(join(root, 'r'), lanes)
    assert.equal(merged.get('x').status, 'fail')
    assert.deepEqual([...lanes.get('x').keys()].sort(), ['?/client', 'folia/bot', 'paper/bot'])
    assert.equal(lanes.get('x').get('paper/bot').status, 'pass')
  } finally { rmSync(root, { recursive: true }) }
})
