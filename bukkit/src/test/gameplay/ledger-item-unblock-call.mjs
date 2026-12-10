import { fixtureJson } from './fixture-json.mjs'
import { record } from './ledger-item-actions.mjs'

let sequence = 0

/**
 * Fixture state a case cannot reach by a player gesture: `/adaptqa proof golem <player> unblock <group,action,args...>`
 * (ProofUnblock). Arguments may not hold spaces or commas. Returns the reply JSON.
 */
export async function unblockCall(env, group, action, ...args) {
    const token = `ub${process.pid.toString(36)}${(++sequence).toString(36)}`
    const spec = [group, action, ...args.map(String)]
    if (spec.some(part => /[\s,]/.test(part) || part === '')) throw new Error(`unblock argument with a space or comma: ${spec.join(' ')}`)
    const reply = await fixtureJson(env.context, `/adaptqa proof golem ${env.name} unblock ${spec.join(',')} ${token}`, `PROOF ${token}`, 20000)
    record(env, `fixture unblock ${group} ${action}`, { args: args.map(String), reply })
    return reply
}
