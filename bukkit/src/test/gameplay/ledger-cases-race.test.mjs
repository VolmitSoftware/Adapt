import assert from 'node:assert/strict'
import { test } from 'node:test'
import { caseFiles, kinds, prove } from './ledger-cases-race.mjs'
import { KIND_MODULES, RACE_SOURCES, productionSources } from './ledger-sources.mjs'

test('kind race is registered to the race module', () => {
  assert.deepEqual(kinds, ['race'])
  assert.equal(KIND_MODULES.race, 'bukkit/src/test/gameplay/ledger-cases-race.mjs')
})

test('a race id hashes its store sources and the lane case file', () => {
  const entry = { id: 'race:stop-cargo-open', kind: 'race' }
  const files = productionSources(entry, { project: process.cwd(), items: { items: [] } })
  assert.ok(files.some(file => file.endsWith('RemoteCargo.java')))
  assert.ok(files.some(file => file.endsWith('AdaptCore.java')))
  assert.ok(caseFiles(entry).includes('bukkit/src/test/client/ui/proof_race.py'))
  assert.ok(Object.keys(RACE_SOURCES).every(id => id.startsWith('race:')))
})

test('ledger-run reports a race id blocked with the lane command', async () => {
  const outcome = await prove({ id: 'race:cargo-double-use', kind: 'race', harness: 'real-client' })
  assert.equal(outcome.status, 'blocked')
  assert.match(outcome.evidence.reason, /proof_lane\.py --ids race:cargo-double-use/)
})
