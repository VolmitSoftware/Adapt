/**
 * Store race checks (kind race): open/close races of the stores that lift items into a window (Remote Cargo, Saddlebag
 * Pets), Rift Access remote views and slot backpacks. Every one needs a real window, a native panel or a server restart,
 * so the real-client lane proves them (proof_race.py, on Paper by default, on Folia with --server folia); this module
 * only names their case files for the code hash and reports them blocked when ledger-run is handed one.
 */
export const kinds = ['race']

export const LANE_RUNNER = 'bukkit/src/test/client/ui/proof_lane.py'
const LANE_CASES = 'bukkit/src/test/client/ui/proof_race.py'
const REGION_CASES = 'bukkit/src/test/client/ui/proof_race_regions.py'
const FIXTURE = 'bukkit/src/test/gameplay/fixture/java/art/arcane/adapt/gameplay/proof/ProofRaces.java'

/** Repo-relative files that define a race case: the lane's race cases (Paper and region-scheduled) and the race fixture. */
export function caseFiles() {
    return [LANE_CASES, REGION_CASES, FIXTURE]
}

/** The real-client lane owns every race id; ledger-run reports where to run it. */
export async function prove(entry) {
    return { status: 'blocked', evidence: { reason: `real-client lane owns ${entry.id}: python3 ${LANE_RUNNER} --ids ${entry.id} (add --server folia for Folia)`, harness: entry.harness } }
}
