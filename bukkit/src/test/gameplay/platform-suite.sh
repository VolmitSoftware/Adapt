#!/usr/bin/env bash
set -uo pipefail

gameplay="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
project_root="$(cd "$gameplay/../../../.." && pwd)"
shards="1"
only=''
ledger=''
ledger_args=()
positional=()
# Ledger mode: plan through ledger-plan.mjs, one platform-run.sh per non-empty shard concurrently, then sweep and summarize.
ledger_suite() {
    local platform="$1" minecraft_version="$2" shard status=0
    case "$platform" in paper|folia|spigot) ;; *) echo "Ledger mode runs on paper, folia or spigot: $platform" >&2; return 2 ;; esac
    [[ "$ledger" == all || -f "$ledger" ]] || { echo "Ledger ids file missing: $ledger" >&2; return 2; }
    [[ "$shards" =~ ^[1-9][0-9]?$ ]] || { echo "Invalid --shards: $shards" >&2; return 2; }
    local run_id tag run_dir
    run_id="$(date +%Y%m%d-%H%M%S)-$$"
    tag="r$$"
    run_dir="$project_root/build/proof/runs/$run_id"
    case "$run_dir" in *[,=@]*) echo "Run directory may not contain , = or @ (platform-run plan syntax): $run_dir" >&2; return 2 ;; esac
    node "$gameplay/ledger-plan.mjs" plan "$run_dir" --ledger-ids "$ledger" --shards "$shards" --run-id "$run_id" --platform "$platform" ${ledger_args[@]+"${ledger_args[@]}"} || return 2
    echo "Proof run: $run_dir"
    # Ledger runs never build: they take the jars already in build/libs (platform-run.sh artifacts).
    ls -l "$project_root"/build/libs/Adapt\ v*\ \[CraftBukkit\]\ *.jar "$project_root/build/libs/AdaptGameplayFixture.jar" > "$run_dir/jars.txt" 2>&1 \
        || { echo "Build the jars first: ./gradlew :bukkit:packedJar :bukkit:gameplayFixtureJar -x test" >&2; return 2; }
    source "$gameplay/qa-lock.sh"
    local multiplexor_root="${ADAPT_QA_MULTIPLEXOR:-$(d="$project_root"; while [[ "$d" != / && ! -x "$d/../ServerMultiplexor/start.sh" ]]; do d="$(dirname "$d")"; done; echo "$(dirname "$d")/ServerMultiplexor")}"
    ledger_planned=()
    for shard in $(seq 1 "$shards"); do [[ -s "$run_dir/shard-$shard.ids" ]] && ledger_planned+=("$shard"); done
    # Deletes leftover instances of this run only: adapt-proof-<shard>-<platform>-<mc>-<tag>- for its planned shards.
    ledger_sweep() {
        local name leftover=0
        proof_mux() { (cd "$multiplexor_root" && ./start.sh --consumer plugin "$@"); }
        while IFS= read -r name; do
            for shard in ${ledger_planned[@]+"${ledger_planned[@]}"}; do
                case "$name" in "adapt-proof-$shard-$platform-${minecraft_version//./}-$tag-"*)
                    echo "Deleting leftover instance: $name"
                    leftover=1
                    with_lock multiplexor proof_mux runtime stop "$name" >> "$run_dir/sweep.log" 2>&1
                    with_lock multiplexor proof_mux instance delete "$name" >> "$run_dir/sweep.log" 2>&1 || echo "Delete failed: $name" >&2
                    ;;
                esac
            done
        done < <(with_lock multiplexor proof_mux instance list 2>/dev/null | sed 's/ (active)//; s/^[[:space:]]*//; s/[[:space:]]*$//')
        release_own_locks
        return "$leftover"
    }
    ledger_workers=()
    ledger_stop() {
        trap - INT TERM
        [[ ${#ledger_workers[@]} -eq 0 ]] || kill -TERM "${ledger_workers[@]}" 2>/dev/null
        wait
        ledger_sweep
        exit 130
    }
    trap ledger_stop INT TERM
    for shard in ${ledger_planned[@]+"${ledger_planned[@]}"}; do
        (
            child=''
            trap '[[ -n "$child" ]] && kill -TERM "$child" 2>/dev/null; [[ -n "$child" ]] && wait "$child"; exit 143' TERM
            # A kicked or crashed actor aborts the whole scenario; resume the ids that never got a result on a fresh instance.
            ids="$run_dir/shard-$shard.ids"
            attempt=0
            while :; do
                ADAPT_QA_PREFIX="adapt-proof-$shard-" ADAPT_QA_INSTANCE_TAG="$tag" ADAPT_PROOF_RUN_ID="$run_id" ADAPT_PROOF_SHARD="$shard" \
                    bash "$gameplay/platform-run.sh" "$platform" "$minecraft_version" "ledger-run=$ids" \
                    < /dev/null >> "$run_dir/shard-$shard.log" 2>&1 &
                child=$!
                wait "$child"
                unit_status=$?
                child=''
                [[ $unit_status -ne 0 && $attempt -lt ${ADAPT_PROOF_RESUMES:-2} ]] || break
                attempt=$((attempt + 1))
                remaining="$run_dir/shard-$shard.resume-$attempt.ids"
                node "$gameplay/ledger-plan.mjs" remaining "$run_dir/shard-$shard.ids" "$project_root/build/proof/results/$run_id-shard-$shard.json" > "$remaining" || break
                [[ -s "$remaining" ]] || break
                echo "RESUME shard $shard attempt $attempt: $(wc -l < "$remaining" | tr -d ' ') ids without a result" >> "$run_dir/shard-$shard.log"
                ids="$remaining"
            done
            echo "$unit_status" > "$run_dir/shard-$shard.exit"
            exit "$unit_status"
        ) &
        ledger_workers+=($!)
    done
    wait
    trap - INT TERM
    ledger_sweep || status=1
    for shard in ${ledger_planned[@]+"${ledger_planned[@]}"}; do echo "Shard $shard exit $(cat "$run_dir/shard-$shard.exit" 2>/dev/null || echo missing): $run_dir/shard-$shard.log"; done
    echo
    node "$gameplay/ledger-plan.mjs" summary "$run_dir" | tee "$run_dir/summary.txt"
    [[ "${PIPESTATUS[0]}" -eq 0 ]] || status=1
    return "$status"
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --shards) shards="${2:-}"; shift 2 ;;
        --only) only="${2:-}"; shift 2 ;;
        --ledger) ledger="${2:-}"; shift 2 ;;
        --only-failed) ledger_args+=(--only-failed); shift ;;
        --ids|--ids-file) ledger_args+=("$1" "${2:-}"); shift 2 ;;
        --help) node "$gameplay/suite-shards.mjs" usage; exit 0 ;;
        *) positional+=("$1"); shift ;;
    esac
done
if [[ -n "$ledger" ]]; then
    ledger_suite "${positional[0]:-paper}" "${positional[1]:-26.3}"
    exit $?
fi
[[ -z "${ledger_args[*]:-}" ]] || { echo "--only-failed, --ids and --ids-file need --ledger" >&2; exit 2; }
[[ ${#positional[@]} -eq 3 && -z "$only" ]] && only="${positional[2]}" && positional=("${positional[@]:0:2}")
if [[ ${#positional[@]} -ne 2 || ! "$shards" =~ ^[1-9][0-9]?$ ]]; then
    node "$gameplay/suite-shards.mjs" usage >&2
    exit 2
fi
platform="${positional[0]}"
minecraft_version="${positional[1]}"
run_dir="$project_root/build/gameplay/reports/suite-$platform-${minecraft_version//./}-$(date +%s)-$$"
mkdir -p "$run_dir"
node "$gameplay/suite-shards.mjs" plan "$run_dir" "$platform" "$shards" "$only" || exit 2
echo "Suite run: $run_dir"

# Forge/NeoForge: run the installer once for the whole suite and let every unit clone the installed instance.
source "$gameplay/qa-lock.sh"
prefix="${ADAPT_QA_PREFIX:-g1-adapt-}"
multiplexor_root="${ADAPT_QA_MULTIPLEXOR:-$(d="$project_root"; while [[ "$d" != / && ! -x "$d/../ServerMultiplexor/start.sh" ]]; do d="$(dirname "$d")"; done; echo "$(dirname "$d")/ServerMultiplexor")}"
mux() { (cd "$multiplexor_root" && ./start.sh --consumer "$platform" "$@"); }
template_exists() {
    with_lock multiplexor mux instance list 2>/dev/null | sed 's/ (active)//; s/^[[:space:]]*//; s/[[:space:]]*$//' | grep -qx "$template"
}
template=''
delete_template() {
    release_own_locks
    [[ -n "$template" ]] || return 0
    case "$template" in "$prefix$platform-"*) ;; *) echo "Refusing to touch $template" >&2; return 1 ;; esac
    template_exists && with_lock multiplexor mux instance delete "$template" >> "$run_dir/template.log" 2>&1
    if template_exists; then echo "Template still present: $template" >&2; return 1; fi
    template=''
}
if installer_loader "$platform" && [[ "$(wc -l < "$run_dir/plan.tsv")" -gt 1 ]]; then
    template="$prefix$platform-${minecraft_version//./}-tpl-$(date +%s)-$$"
    trap 'delete_template' EXIT
    started=$SECONDS
    lock="create-$platform"
    source_args=()
    while IFS= read -r argument; do source_args+=("$argument"); done < <(server_source_args "$platform" "$minecraft_version" "$project_root")
    if ! with_lock "$lock" mux server create "$template" "${source_args[@]}" --isolated > "$run_dir/template.log" 2>&1; then
        with_lock "$lock" mux server create "$template" "${source_args[@]}" --isolated --auto-build >> "$run_dir/template.log" 2>&1
    fi
    if template_exists && [[ -f "$(with_lock multiplexor mux instance path "$template" | tail -1)/.server-source" ]]; then
        echo "Template $template installed in $((SECONDS - started)) s; units clone it"
        export ADAPT_QA_TEMPLATE_INSTANCE="$template"
    else
        echo "Template install failed after $((SECONDS - started)) s (see $run_dir/template.log); units run the installer themselves"
        delete_template
    fi
fi

worker() {
    local shard="$1" index=0 status=0 child='' unit_shard group plan cases slice label
    trap - EXIT
    trap '[[ -n "$child" ]] && kill -TERM "$child" 2>/dev/null; [[ -n "$child" ]] && wait "$child"; exit 143' TERM
    while IFS=$'\t' read -r unit_shard group plan cases slice label; do
        if [[ "$unit_shard" == "$shard" ]]; then
            [[ "$cases" == - ]] && cases=''
            local tag=''
            [[ "$shards" -gt 1 ]] && tag="s$shard"
            ADAPT_QA_INSTANCE_TAG="$tag" ADAPT_QA_CONTRACT_SLICE="$slice" \
                bash "$gameplay/platform-run.sh" "$platform" "$minecraft_version" "$plan" $cases < /dev/null > "$run_dir/$index.log" 2>&1 &
            child=$!
            wait "$child"
            local unit_status=$?
            child=''
            echo "$unit_status" > "$run_dir/$index.exit"
            [[ $unit_status -eq 0 ]] || status=1
            node "$gameplay/suite-shards.mjs" block "$run_dir" "$index"
        fi
        index=$((index + 1))
    done < "$run_dir/plan.tsv"
    echo "$status" > "$run_dir/shard-$shard.exit"
}

workers=()
stop_workers() {
    trap - INT TERM
    kill -TERM "${workers[@]}" 2>/dev/null
    wait
    exit 130
}
trap stop_workers INT TERM
[[ -n "$template" ]] && trap 'delete_template' EXIT
for shard in $(cut -f1 "$run_dir/plan.tsv" | sort -nu); do
    worker "$shard" &
    workers+=($!)
done
wait
echo
node "$gameplay/suite-shards.mjs" summary "$run_dir" "$platform" "$minecraft_version" | tee "$run_dir/summary.txt"
status="${PIPESTATUS[0]}"
delete_template || status=1
exit "$status"
