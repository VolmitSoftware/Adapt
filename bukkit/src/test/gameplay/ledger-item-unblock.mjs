import { CASES as GOLEM } from './ledger-item-unblock-golem.mjs'
import { CASES as CHALK, OBTAIN as CHALK_OBTAIN } from './ledger-item-unblock-chalk.mjs'
import { CASES as ITEMS } from './ledger-item-unblock-items.mjs'

/** Item cases that need fixture state no player gesture reaches inside one test (set or read through the product's own code). */
export const UNBLOCK_CASES = Object.freeze({ ...GOLEM, ...CHALK, ...ITEMS })

/** Fixture obtain paths for items no player path produces on this build. */
export const UNBLOCK_OBTAIN = Object.freeze({ ...CHALK_OBTAIN })
