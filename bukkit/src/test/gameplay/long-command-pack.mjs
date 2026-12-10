// node long-command-pack.mjs <serverDirectory> <projectRoot>: writes the proof long-command data pack before the server starts
import { writeLongCommandPack } from './ledger-beats.mjs'

const [serverDirectory, projectRoot] = process.argv.slice(2)
if (!serverDirectory || !projectRoot) {
  console.error('usage: node long-command-pack.mjs <serverDirectory> <projectRoot>')
  process.exit(2)
}
console.log(`long-command pack: ${writeLongCommandPack(serverDirectory, projectRoot)} functions`)
