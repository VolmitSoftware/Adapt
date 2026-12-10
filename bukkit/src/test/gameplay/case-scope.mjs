import { AsyncLocalStorage } from 'node:async_hooks'

/**
 * The case a piece of async work belongs to. ledger-run proves each case inside caseScope.run({ id, signal }); the
 * store follows every await and timer that work starts, so a polling loop a timed-out case left running still carries
 * that case's (aborted) signal while the next case runs.
 */
export const caseScope = new AsyncLocalStorage()

/** Throws the abort reason when the work calling it belongs to an aborted case. */
export function throwIfCaseAborted() {
    const signal = caseScope.getStore()?.signal
    if (signal?.aborted) throw signal.reason ?? new Error(`case ${caseScope.getStore()?.id ?? ''} was aborted`)
}

/**
 * Makes the shared scenario context's sleep, waitUntil and command throw for work of an aborted case, and sleep end
 * the moment its case aborts. The Multiplexor's own versions only watch the whole run's signal. Wraps once.
 */
export function guardContext(context) {
    if (!context || context.caseGuarded) return context
    const { sleep, waitUntil, command } = context
    context.caseGuarded = true
    if (context.bot) caseGuard(context.bot)
    context.sleep = (milliseconds, current) => {
        throwIfCaseAborted()
        const own = caseScope.getStore()?.signal
        return sleep.call(context, milliseconds, current ?? (own ? AbortSignal.any([context.signal, own].filter(Boolean)) : undefined))
    }
    context.waitUntil = (predicate, options = {}) => {
        throwIfCaseAborted()
        const own = caseScope.getStore()?.signal
        const signal = options.signal ?? (own ? AbortSignal.any([context.signal, own].filter(Boolean)) : undefined)
        return waitUntil.call(context, predicate, signal ? { ...options, signal } : options)
    }
    context.command = (...args) => {
        throwIfCaseAborted()
        return command.apply(context, args)
    }
    return context
}

/**
 * Mineflayer plugin: a bot's chat throws, and its packet writes are dropped, for work of an aborted case, so a leftover
 * loop that sends through bot.chat (ledger-beats operator.run) or writes packets (clicks, digs) stops reaching the server.
 * A write is dropped rather than thrown: a timer the dead case started may be the caller, and a throw there would take
 * the shard down. Work outside any case (mineflayer's own physics, keepalive) is untouched.
 */
export function caseGuard(bot) {
    if (bot.caseGuarded) return
    bot.caseGuarded = true
    const chat = bot.chat?.bind(bot)
    if (chat) bot.chat = (...args) => { throwIfCaseAborted(); return chat(...args) }
    const client = bot._client
    if (client && !client.caseGuarded) {
        client.caseGuarded = true
        const write = client.write.bind(client)
        client.write = (...args) => {
            if (caseScope.getStore()?.signal?.aborted) return undefined
            return write(...args)
        }
    }
}
