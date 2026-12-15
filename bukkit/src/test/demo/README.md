# Adapt demo studio

Records Adapt gameplay and UI footage on a real Minecraft 26.2 client, joined to a burner Paper 26.3 server, and stores finished WebM clips. Work is tracked per clip in a ledger. `footage.py` records ledger rows on a lane, checks each take against its assertions, encodes and verifies the clips, and files the finals.

Run everything from the Adapt project root, or from a worktree of it. Scripts are Python 3.14.

## Commands

| Command | Purpose |
|---|---|
| `python3.14 bukkit/src/test/demo/footage.py --lane 1 --ids base:adapt:agility/air_dash,ui:mutate` | Record the listed ledger rows on lane 1 and file their finals. |
| `python3.14 bukkit/src/test/demo/footage.py --lane 1 --ids ability:axes-agility:1 --review build/demo/review` | Record one pair ability and copy the clip with a contact sheet and three frames into the review folder. |
| `python3.14 bukkit/src/test/demo/footage_hold.py --lane 2 --minutes 30` | Start a stage and hold it open for authoring. |
| `python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 rcon 'adaptqa demo set arena'` | Send a console command to a held stage. |
| `python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 op chat '{"command": "adapt"}'` | Send a bridge operation to a held stage. |
| `python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 ui` | Print the Adapt UI probe of a held stage. |
| `python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 stop` | Release a held stage. |
| `python3.14 bukkit/src/test/demo/footage_try.py --lane 2 --ids ability:axes-agility:1 --mark` | Run a row's scenario on a held stage without recording and store the verdict as `trial`. |
| `python3.14 bukkit/src/test/demo/footage_worker.py --lane 1 --populations ability --groups axes` | Claim and record ledger rows until none is left. |
| `python3.14 bukkit/src/test/demo/footage_upload.py --once` | Upload `ready` finals (needs `ADAPT_DEMO_BUCKET` and `ADAPT_DEMO_PUBLIC_BASE`). |
| `python3.14 bukkit/src/test/demo/footage_manifest.py --out build/demo/manifest` | Generate the clip manifest from the checkout. |
| `python3.14 bukkit/src/test/demo/ledger.py sync --manifest build/demo/manifest/manifest.jsonl` | Merge a generated manifest into the ledger. |
| `python3.14 bukkit/src/test/demo/ledger.py summary` | Print the status counts per population. |
| `python3.14 bukkit/src/test/demo/coverage.py --ledger <manifest.jsonl> --out <coverage.html>` | Write the coverage page. |
| `uv run --no-project --python 3.14 --with pillow python -m unittest discover -s bukkit/src/test/demo/tests -p 'test_*.py'` | Unit tests. Without Pillow the Golemancy media tests are skipped. |

`footage.py` options: `--lane N` (default 1), `--ids` (required, comma separated ledger ids), `--ledger <path>`, `--review <folder>`, `--skip-build`, `--opponent` (record only the rows that need the opponent client, on an opponent stage; see Opponent). `footage_worker.py` takes the same `--opponent` switch: with it the lane claims only opponent rows and stages them offline, without it the lane skips them. `footage_hold.py` options: `--lane N` (default 2), `--minutes` (default 30), `--skip-build`. `footage_ctl.py` takes `--lane N` (default 2) and one of `rcon`, `op`, `ui`, `state`, `stop`. `ledger.py` takes `sync`, `compact`, `summary` or `requeue`, plus `--manifest` (for `sync`) and `--ledger`. Every script prints its options with `--help`.

### Exit codes

| Code | Meaning |
|---|---|
| 0 | Every selected row ended as `ready`, was skipped, or was marked `untested` without a stage run. |
| 1 | A row ended as `failed`, or cleanup reported errors. |
| 2 | An id is not in the ledger, or the lane is held by another run. |

`footage.py` ends with `finals: <folder> (<size> MB)` and `failed: <ids or none>`. `footage_manifest.py` exits 2 on a missing or malformed input.

## Environment

Paths the studio resolves from the checkout are resolved from the main checkout, so a git worktree under `.worktrees/<name>` finds the same siblings as the main checkout does. Each can be pointed elsewhere.

| Variable | Meaning |
|---|---|
| `ADAPT_DEMO_MULTIPLEXOR` | Multiplexor workspace that holds `start.sh`. Default `ServerMultiplexor` beside the main checkout. Used by every Multiplexor command of the studio and of `bukkit/src/test/client/run.py`. |
| `ADAPT_DEMO_GRADLE_LOCK` | Lock file shared by every Gradle call of the studio. Default `build/demo/gradle.lock`. |
| `ADAPT_DEMO_GRADLE_ARGS` | Extra arguments appended to every Gradle command, split like a shell command line, for example `-PlocalIrisDirectory=/work/iris -PlocalVolmLibDirectory=/work/volmlib`. Empty by default. |
| `ADAPT_DEMO_IRIS_LIBS` | Folder that holds the packed Iris jar (`Iris*-packed.jar`, newest wins). Default `Iris/build/libs` beside the main checkout. |
| `ADAPT_DEMO_IRIS_PACK` | Folder of the Iris `overworld` pack. Default `IrisDimensions/overworld` two levels above the main checkout. |
| `ADAPT_DEMO_PRISM_INSTANCE` | Folder name of the Prism instance the lane clients are copied from. Required; there is no default, and a stage refuses to start without it. |
| `ADAPT_DEMO_LEDGER` | Ledger file. Default `build/demo/ledger/manifest.jsonl`. The `--ledger` option overrides it. |
| `ADAPT_DEMO_FINALS` | Root folder of the finals. Default `build/demo/finals`. |
| `ADAPT_DEMO_BUCKET` | rclone destination of the uploads, `<remote>:<bucket>/`. No default; nothing is uploaded without it. |
| `ADAPT_DEMO_PUBLIC_BASE` | Public URL that serves the bucket, `https://<host>/`. No default; nothing is uploaded without it. |
| `ADAPT_DEMO_KEEP_COPIES` | When set, lane client copies stay after a run and are reconfigured in place on the next one. |

Recording needs a packed Iris jar, the Iris `overworld` pack, Prism Launcher with the instance named by `ADAPT_DEMO_PRISM_INSTANCE` (a Fabric 26.2 instance signed in to the account that should appear in the clips), the Multiplexor workspace, ffmpeg, and ViaVersion and ViaBackwards jars in `build/demo/via/` named `ViaVersion.jar` and `ViaBackwards.jar`. A missing Via jar stops the start with the names it lacks.

Insight's sheet requires Gloss. Build its packed jar in `Gloss` beside the main checkout before recording. The studio copies the newest nonempty `Gloss v*.jar` into the run's `jars/Gloss.jar` and installs it before the server boots. `footage.py` starts a stage without extra plugins, so an entry that lists Gloss cannot be recorded for now. No other plugin name is accepted.

## Footage run

`footage.py` takes ledger ids and, for each, builds the takes the row needs, records them all on one stage, then encodes, verifies and files the clips row by row.

1. Rows are looked up in the ledger. A row that is `ready`, `uploaded` or `accepted` at the current build commit (`git rev-parse --short=7 HEAD`) is skipped with `[SKIP]`.
2. Each selected row is turned into takes (see Rows and scenarios). A row without a scenario file or sheet entry becomes `untested` with `no scenario written yet`; a row whose takes lack an `assert` list becomes `untested` with `scenario has no assertion`. If nothing is runnable the run ends with exit 0 and starts no stage.
3. The remaining rows are set to `recording` with the build commit and the client and server versions. One stage starts for all of them (see Stage). A run plays on one world; rows that need different sheet worlds cannot share a run.
4. Every take is shot with up to 3 attempts (`RETAKES`). Each prints `[TAKE]`, `[FAIL]` or `[SKIP]`, the evidence detail and `(takes=<n>)`.
5. Base rows then get an observer export from the replay. An export error fails the take with `observer export: <error>`.
6. The stage is stopped, the client copy is deleted, and each row is finished: encode, verify, store, review frames. The row ends as `ready` with its finals, or `failed` with the reason. The ledger row also records `attempts`, per-step `timings`, `dirty_tree` (uncommitted tracked changes at the start) and the `assertion_result` lines.
7. Sources of a `ready` row (live capture, observer MP4, replay) are removed. A failed row keeps them.

Output of a run lives in `build/demo/footage/lane-<N>/`: `jars/`, `replays/`, `intermediate/` (the live pov capture `<id>-pov-live.mp4` with its encoder log, and `<id>-observer.mp4`), `logs/`, `final-work/` (removed at the end), and the Gradle logs `build.log`, `mod-build.log` and `client-build.log`. The logs are `<stamp>-server-install.log` (first boot), `<stamp>-server.log` and `<stamp>-client.log`, where `<stamp>` is the part of the server name after `adapt-footage-<lane>-`.

### Rows and scenarios

| Population | Takes | Scenario source | Finals |
|---|---|---|---|
| `base` | One take, pov live capture plus observer export from the replay. | The row's `scenario` (`sheet`, `entry`): an entry of `sheets/<skill>.json`, forced to `povCapture`. | `<pov>` and `<observer>` WebM. |
| `upgrade` | One take, pov live capture plus observer export. | The key `<upgrade id>` of `scenarios/upgrades/<skill>.json`. | `<pov>` and `<observer>` WebM. |
| `ability` | One take, pov live capture. | The key `<partner>-<slot>` of `scenarios/abilities/<lead>.json`. | One pov WebM. |
| `ui` | One take, pov live capture, no adaptation claim. | `scenarios/ui/<flow>.json`. | One pov WebM. |

Upgrade, ability and UI takes have `claim` forced to false; their `grants` set up the skills, the mutation and the learned levels. An ability entry needs a `mark` beat named `trigger` and may set `world` (for example `minecraft:the_nether`) and `opponent`. An entry with `draft` is never recorded; `footage_try.py` runs it when `ADAPT_DEMO_TRY_DRAFTS` is set. A UI take has the id `ui-<flow>`.

## Stage

The stage is one burner server and one lane client, started by `Studio.start` and removed by `Studio.stop`.

### Build

Gradle calls run through `lockf -k <ADAPT_DEMO_GRADLE_LOCK> ./gradlew --no-daemon --offline <tasks>` plus `ADAPT_DEMO_GRADLE_ARGS`, so lanes never run Gradle at the same time. The build phase holds `build/demo/build.lock` and runs, unless `--skip-build`: `prepareGameplay` in the project root and `shadowJar -PminecraftVersion=26.2` in `adapters/fabric` (the Adapt Fabric mod for the client). It then checks the pinned client mods, builds the client bridge with `bukkit/src/test/client/build.sh`, and copies `adapt-client-qa.jar`, `Adapt.jar`, `AdaptGameplayFixture.jar` and the Fabric mod (as `AdaptMod.jar`) into the run's `jars/`. The server and the client copy take their jars from that folder, so a build started by another lane never changes the jars of a running lane. `--skip-build` skips the Gradle tasks only; rebuild with `prepareGameplay` after editing fixture Java.

### Server

- Multiplexor command: `server create adapt-footage-<lane>-<stamp> --type paper --mc 26.3 --isolated`, a port from `build/demo/ports.json`, `gameplay prepare`, then `runtime start --no-console`. Every Multiplexor command holds `build/demo/mux.lock`.
- `level-seed=78264193`, so the Nether has the same terrain on every run.
- Online mode (`online-mode=true`) plus a `.adapt-footage` marker file in the server folder. The gameplay fixture refuses an online server without that marker, so only a footage stage may run online. The loopback and isolated checks still apply. An opponent stage runs offline instead, without the marker (see Opponent).
- ViaVersion and ViaBackwards from `build/demo/via/`, so the 26.2 client joins the 26.3 server.
- Plugins: the Adapt jar, the fixture, Iris with the `overworld` pack, and Gloss when requested.
- After the first boot the studio sets `actionbarNotifyXp`, `actionbarNotifyLevel` and `actionbarNotifyMasterLevel` to `false` in `plugins/Adapt/adapt.toml`, so no XP or level popup appears in a clip. Unless the batch skill is `discovery` or Gloss is required, it also sets `enabled` to `false` at the top of `plugins/Adapt/skills/adapt/discovery.toml`, because a fresh server would otherwise play the Discovery celebration on the first look at a block or biome. Either edit fails the start when its key is missing from the top level of the file.
- The restart reads the server pid from `runtime status` before `runtime stop --graceful`, then polls `runtime status` every `RUNTIME_POLL` (1 s) until the runtime is stopped and the pid has exited, for up to `RUNTIME_EXIT_TIMEOUT` (120 s). Only then does it move the first-boot log away and run `runtime start`. A `runtime start` that fails prints `[RESTART] <error>; starting again in 5 s` and runs once more.
- Adapt writes a `models.toml` entry the first time it renders each GUI element, and a change to that file makes the config hotload reopen every open Adapt GUI. The studio keeps the server's `plugins/Adapt/models.toml` in `build/demo/models-cache-<sha12>.toml` (first 12 hex digits of the SHA-256 of the staged `Adapt.jar`) when it removes the server, and copies it back before the second boot. A different jar starts from a fresh file. The cache is replaced only when this run restored it or the new file holds every table the cache holds, and every other `models-cache-*.toml` is deleted. For a `golemancy` start the studio first sends `adaptqa demo warm`, which resolves one item of each Golemancy kind so their models are written before the client connects.
- Before the first take the studio sends `tps` over RCON every 2 s until the 1-minute value is at least `TPS_MINIMUM` (19.0), for up to `TPS_TIMEOUT` (180 s), and prints `[TPS]` with the value or a warning. Adapt thins its sounds and particles below 19 TPS and drops the low-priority ones below 17, and a server sits near 16.7 right after world creation, so a take recorded before the wait would miss its evidence.
- At the end the studio stops the server gracefully, copies `latest.log` to `logs/<stamp>-server.log`, keeps the models cache, and deletes the Multiplexor instance. Ports of the run are released.

### Client

Each lane client is a copy of the Prism instance named by `ADAPT_DEMO_PRISM_INSTANCE`, named `AdaptFootage-<lane>` (title `Adapt Footage <lane>`). The source instance itself is only read, and a lane copy is never accepted as the source.

- The copy leaves out `minecraft/saves`, `logs`, `screenshots`, `crash-reports`, `flashback`, `downloads`, `command_history.txt`, `debug-profile.json` and `realms_persistence.json`. It removes the mods whose file names start with `dynamic-fps`, `ixeris`, `crashassistant` or `controlify`. It drops the keys `uuid`, `ManagedPack*`, `lastLaunchTime`, `lastTimePlayed` and `totalTimePlayed` from `instance.cfg`, and sets console off with a 1024 to 4096 MB heap. The game folder is `minecraft`. An existing lane copy is reused as it is.
- Every run refreshes what the studio owns: the bridge settings in `OverrideJavaArgs` and `JvmArgs` (`-Dadapt.qa.hidden=true`, bridge port, a fresh token, output folder), the window keys (`OverrideWindow`, `MinecraftWinWidth` 1920, `MinecraftWinHeight` 1080), the mods pinned in `bukkit/src/test/client/mods.json` (a different Flashback version stops the run, because the bridge is built against Flashback 0.43.6), `adapt-client-qa.jar`, the Fabric mod as `Adapt.jar`, `config/flashback/flashback.json`, and `options.txt`.
- `options.txt` gets vsync off (`enableVsync:false`), `maxFps:60`, `fullscreen:false`, `pauseOnLostFocus:false`, `autoJump:false`, the tutorial and onboarding prompts off, and every sound category (`master`, `music`, `record`, `weather`, `block`, `hostile`, `neutral`, `player`, `ambient`, `voice`, `ui`) at `0.0`.
- The client launches on Prism's default account, never an offline name: `open -g -j -n -a "Prism Launcher" --args --launch AdaptFootage-<lane> --server 127.0.0.1:<port>`. `open -g -j` starts Prism hidden and in the background. A running Prism reloads the copy's settings first by briefly moving the instance folder out of its instance folder and back; a running client blocks this. A newly copied folder is unknown to Prism until it rescans, and the studio waits for the rescan and launches once more.
- A watchdog polls every 0.1 s. Whenever Prism is the frontmost app it activates the app that was in front before, because Prism activates itself on start even under `open -g`. Every third poll it kills with `kill -9` any lane client that macOS lists as a foreground app. The console prints `[FOCUS] gave the front back <n> times; killed <n> foreground clients` at the end.
- The client window is hidden: the bridge reports `hiddenRenderer` true, `windowVisible`, `windowFocused` and `mouseGrabbed` false and `cursorMode` GLFW normal (212993), and an unsafe state stops startup. The studio sends `fit-window` with 1920x1080 and waits up to `WINDOW_FIT_TIMEOUT` (5 s) for `renderWidth` and `renderHeight` to match. On a HiDPI screen GLFW creates a hidden window with a framebuffer of twice its size and never reports the change, so in hidden mode `fit-window` sets the game's render target itself (`Hidden render target of 3840x2160 set to 1920x1080` in the client log). Live capture still reads the real render target and rejects a size mismatch.
- A run stops with an error when the lane's game is already running. At the end the studio quits the client, copies its `latest.log` to `logs/<stamp>-client.log` and deletes the `AdaptFootage-<lane>` copy. An opponent stage does the same for `AdaptFootage-<lane>-opponent`, with `logs/<stamp>-opponent.log`.

### Actor

The studio actor is the first player without the `AQA` prefix to join the server, which is the account the lane client launched with. After connecting, the studio sends `adaptqa demo studio-actor` and requires the reply to name the player the client reports. A client that joined with an `AQA` name stops the start. The fixture commands and the gameplay fixtures' guards accept the actor and any `AQA`-prefixed player, and no other. The actor wears that account's skin from the online session. After the warm-up the studio polls the bridge's `skinLoaded` every `SKIN_POLL` (0.5 s) until it is true or `SKIN_TIMEOUT` (30 s) have passed since the connection, and prints `[SKIN] loaded <seconds>` or `[SKIN] default <seconds>`. Visual confirmation of the skin remains required.

An online start then sends `adaptqa demo skin-export <actor> <actor>`. The fixture writes the actor's signed `textures` profile property (value and signature, as the server received it from the session) with the player's name and uuid to `plugins/AdaptGameplayFixture/skins/<actor>.json` and replies `ADAPT_QA DEMO SKIN <path>`. The studio copies the file to `build/demo/skin/<actor>.json` and prints `[SKIN] cached the signed skin of <actor>`. The file is public signed profile data, not a credential, and its contents are never printed. A refused export prints a warning and the online run goes on.

The start ends with a warm-up that places the actor on the `arena` set and waits `WARM_UP_TICKS` (400) client ticks so the chunks around the plate are loaded before the first take.

## Lanes

- `build/demo/lane-N.lock` keeps two runs off one lane and is released when the run ends. A held stage (`footage_hold.py`) takes the same lock.
- A footage run records in `build/demo/footage/lane-<N>/`, a held stage in `build/demo/hold/lane-<N>/`. One lane has one stage at a time; use different lanes to run in parallel.
- `build/demo/build.lock` serializes the build phase (see Build). `build/demo/mux.lock` serializes every Multiplexor command and is taken per command, so the status polls of a restart let other lanes run theirs. The two locks are never held together.
- The server port and the client bridge port come from `build/demo/ports.json`. Each port is bind-tested while `mux.lock` is held and recorded with the run's process id. A port recorded by a live run is never handed out again, records of ended runs are dropped, and a run removes its own ports when it stops.
- Each run has its own server instance, bridge token and client copy.
- The launcher starts in a separate process session, so ending the initiating run's process group does not stop clients on other lanes. Cleanup stops only the run's own client.

## Ledger and manifest

The ledger is a JSON Lines file with one row per clip id. An update appends the whole merged row, and the last line for an id wins. Writers hold a `flock` on `<ledger>.lock`. `ledger.py compact` rewrites the file with one line per id, and `ledger.py sync` merges a generated manifest: new ids take the status of the manifest row (`pending` or `untested`), existing rows keep their state fields (`status`, `reason`, `attempts`, `build_commit`, `mc_client`, `mc_server`, `takes`, `finals`, `assertion_result`, `timings`, `updated`) and take everything else from the manifest. `sync` compacts afterwards.

Statuses: `pending`, `recording`, `recorded`, `passed`, `failed`, `blocked`, `untested`, `unsupported`, `ready`, `uploaded`, `accepted`, `retired`.

`footage_manifest.py` generates the rows from the checkout: `gameplay/adaptation-matrix.json`, `sheets/*.json`, the upgrade files in `bukkit/src/test/gameplay/upgrades/`, the gameplay case files `adaptation-*actions.mjs` (for the assertion text of each base row), and the pair ability names in `content/src/main/resources/adapt/lang/pairs/<lead>/en_US.toml`. It writes `manifest.jsonl` and prints the count per population. The row ids are `ui:<flow>`, `base:<adaptation id>`, `upgrade:<adaptation id>` and `ability:<lead>-<partner>:<slot>`. A base row is `pending` when its sheet entry is not a skip or a gameplay case exists; upgrade and ability rows start `untested` until a scenario is tried.

Each row carries `r2_keys`, the storage keys of its finals, as templates with a `{commit}` placeholder, for example `adapt-assets/demos/<skill>/<slug>.{commit}-pov.webm` or `adapt-assets/demos/mutations/<lead>-<partner>/<slot>-<name>.{commit}-pov.webm`.

## Finals

A final is stored under `ADAPT_DEMO_FINALS/<r2 key>` with the build commit in the name. Storing computes the SHA-256, copies through a `.part` file, and refuses to replace a different file at the same key. Before a row is finished, the finals of its keys at the current commit are removed unless the row is `uploaded` or `accepted`. The ledger keeps `path`, `r2_key`, `sha256` and `bytes` per final.

`finals.upload` copies `ready` rows to `ADAPT_DEMO_BUCKET` with `rclone copy --immutable` (`Content-Type: video/webm`, `Cache-Control: public, max-age=86400`), checks size and MD5 with `rclone lsjson --hash`, and fetches one uploaded key from `ADAPT_DEMO_PUBLIC_BASE`. Without both settings, or without the rclone remote the bucket names, it reports `blocked: ...` and runs nothing. Verified rows become `uploaded` with their public `urls`. `finals.prune_uploaded` deletes local finals only for rows that are `uploaded` with `upload_verified`. `footage_upload.py` runs both in a loop.

## Verify and review

Every clip is checked by `media_verify.verify` before it is stored:

| Check | Rule |
|---|---|
| Duration | Between 0.5 and 1.8 times the row's `expected_seconds` (12 when unset). The manifest sets it from the entry's `maxTicks`, clamped to 8 to 20 s for a base row, 10 s for an ability, 20 s for a UI flow. |
| Black | 8 sampled frames, each mean luma at least 16. |
| Frozen | Mean absolute difference of 160x90 gray frames at 4 per second over the middle 80 percent of the clip at least 0.05. |
| Capture rate | A pov clip whose live capture ran under 25 fps (`MIN_CAPTURE_FPS`) fails. |
| Green corruption | The same scan as Take and clip checks. |

A failed check fails the row with the reasons; a failed angle removes the finals stored for earlier angles of that row.

**Single clips.** The pov live capture is cut by the first 0.5 s (`LIVE_TRIM_SECONDS`), the observer clip is not, both are encoded to VP9 without audio at CRF 27, 30, 33, 36 or 39, whichever first fits 25,000,000 bytes.

**Review.** With `--review <folder>`, each stored clip is copied there with `<name>-sheet.png`, a contact sheet of 6 evenly spaced frames in 3 columns of 640 px, and `<name>-frame1.png` to `-frame3.png`, full-size frames from the middle of each third. `contact_sheet.py` has no command line.

**Coverage.** `coverage.py` renders one table per population with the status, assertion result, build commit, versions and a clip link. The link is the first public URL an upload recorded for `uploaded` and `accepted` rows, and a relative path to the local final for `passed` and `ready` rows. `pending`, `recording`, `recorded` and `untested` rows are shown as `untested`.

## Authoring a scenario

1. Start a held stage on a free lane and wait for the `[HOLD]` line, which names `build/demo/hold/lane-<N>/session.json`:

   ```
   python3.14 bukkit/src/test/demo/footage_hold.py --lane 2 --minutes 30
   ```

   The stage is the same as a footage run's, minus the recording. The session file holds the bridge port and token, the server folder, the actor and the plate origin, and is removed when the hold ends. The hold ends at the time limit or when `footage_ctl.py ... stop` writes the stop file.

2. Set the scene and look at the screen from another shell:

   ```
   python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 rcon 'adaptqa demo set sparring'
   python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 rcon 'adapt set skill axes 30 player={actor}'
   python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 op keybind '{"name": "key.adapt.open_skills"}'
   python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 ui
   python3.14 bukkit/src/test/demo/footage_ctl.py --lane 2 state
   ```

   `rcon` replaces `{actor}` and prints the reply. `op <operation> '<json>'` sends one bridge operation and prints `ok`, `screen`, `ticks`, `cursor` and `container` from the reply. `ui` prints the UI probe: the open screen, its `title`, `state` and a `widgets` list of `id`, `kind`, `label`, `x`, `y`, `w`, `h`, `enabled`, `focused`, `hovered` and `state`. Widget ids from this dump are what `point`, `waitUi` and `ui` assertions name. `state` prints the bridge state without its events.

3. Write the beats in a scenario file (see Scenario files) from what the dump shows: `waitUi` before each step that needs a screen, `point` then `mouse` to click, `mark` at the moment the effect should start.

4. Add at least one `assert`. Probe the effect with the hold still open, for example `rcon 'adaptqa demo fired {actor} adapt:mutated/axes/adapt/swords/first'` or `rcon 'adaptqa demo snapshot {actor} probe'`, and compare it before and after the action.

5. Try the row on the held stage with `footage_try.py --lane 2 --ids <id> --mark`, release the stage with `footage_ctl.py --lane 2 stop`, add the id to the ledger with `footage_manifest.py` and `ledger.py sync` if it is new, and run `footage.py --lane 1 --ids <id> --review <folder>`.

## Scenario files

A scenario entry is the same object as an entry of a sheet (see Sheets), with these differences. `scenarios/ui/<flow>.json` is read as one entry; `scenarios/upgrades/<skill>.json` and `scenarios/abilities/<lead>.json` hold one entry per key (see Rows and scenarios).

| Field | Meaning |
|---|---|
| `assert` | List of assertions (see Assertions). Required by `footage.py`: a take without one cannot pass. |
| `grants` | RCON commands run after the adaptations are cleared and before the prerequisite claims, for state the claim command cannot set, such as `adapt unmutate all player={actor}`, `adapt set skill axes 30 player={actor}`, `adaptqa demo mutate {actor} axes swords` and `adaptqa demo learn {actor} adapt:mutated/axes/adapt/swords/first 3`. `{actor}` is replaced. |
| `claim` | `false` skips the claim of the entry's own adaptation at `level`. Upgrade, ability and UI takes force it. Default `true`. |

The `demo` console commands used by scenarios, besides the ones under Sets: `adaptqa demo mutate <player> <lead> <partner>` mutates two skills through the same rules as the mutate screen. `adaptqa demo learn <player> <adaptation> <level>` learns a pair ability or upgrade at a level without costs, which console claims cannot do, and fails with the refusal when it is not learned. `adaptqa demo trace <player> <ability>` gives a pair ability without a cooldown a 1 ms one so `fired` sees every run. `adaptqa demo luck <player> <adaptation>` makes its chance rolls succeed, `config <player> <adaptation> <field> <values>` sets one numeric config field for the stage, and `tick <player> <ability> <times>` runs an interval ability's tick that many times. `target <player> <tag>` names the attack target of the nearest tagged mob, `flags <player> <tag> [objective]` its invisible and glowing flags, and `offers <player>` the last enchanting table offers. `barter <item> [amount]` fixes piglin barter outcomes and `bite <ticks>` makes a cast hook bite quickly, both for two minutes. `brew-stamp <player>` marks the potion in the player's hand as brewed by that player. `adaptqa demo snapshot <player> <label>` writes the actor's gameplay snapshot to `demo-probes/<label>.json` in the fixture's data folder and replies with the path. `adaptqa demo fired <player> <adaptation>` replies with the time the mutated adaptation is next ready, in epoch milliseconds, or 0 when it never fired. `adaptqa demo studio-actor` replies with the studio actor's name.

## Assertions

An assertion is `{"probe": ..., "op": ..., "value": ..., "text": "<what it proves>"}`. `text` is required and is printed as `[ASSERT] <id> PASS|FAIL <text>: <detail>`. Probes are read once before the recording starts (after the prelude) and once after it stops, and the op compares the two. A failed assertion fails the take, which is then shot again like any failed take, and the row fails when the last attempt fails.

| Probe | Reads | Fields |
|---|---|---|
| `snapshot` | The actor's gameplay snapshot (`adaptqa demo snapshot`). | `path`: list of keys into the snapshot, for example `["stats", "swords.mutated.bleed-damage"]`. |
| `fired` | The ready-at stamp of a mutated adaptation. | `adaptation`: its id. |
| `client` | The bridge state. | `path`: list of keys. |
| `ui` | The Adapt UI probe. | `path`: list of keys into the probe tree, or `widget` or `widgetPrefix` for presence (op `exists`, the default). |
| `command` | The RCON reply of `command` (`{actor}` replaced). | `command`; op `match` (the default) with `value` as a regular expression. |

| Op | Passes when |
|---|---|
| `delta>=`, `delta<=`, `delta>`, `delta<` | After minus before (a missing before counts as 0) compares to `value`. Numeric only. |
| `after==`, `after>=`, `after<=`, `after!=` | The value after the take compares to `value`; non-numeric values compare for equality. |
| `changed` | Before and after differ. |
| `exists` | The widget is present after the take. |
| `match` | The regular expression `value` matches the reply. |

A path that is missing after the take fails the assertion. Validation rejects an unknown probe or op, a `snapshot` or `client` assertion without a `path` list, a `fired` without an adaptation, a `command` without a command, and a `delta` or `after` op without a scalar `value`.

## Per take

1. `adaptqa demo set <set>`, `demo actor`, `demo sparring`, clear adaptations, run the entry's `grants`, claim each of the entry's `prerequisites`, claim the adaptation at `level` (not for `"claim": false`). Every claim reply must carry Adapt's success colour (`§x§0§0§f§f§0§0`, the colour of `FConst.COLOR_SUCCESS`, the same in every language); any other reply stops the preparation with `The claim of <name> at level <level> was refused: <reply>`.
2. `pre` commands.
3. `adaptqa demo sync <actor>`, so the client shows the inventory the server holds after `pre`.
4. 60-tick settle (`PRE_SETTLE_TICKS`).
5. `prelude` beats.
6. The assertions are read (before).
7. Recording starts. The live pov capture starts right after it.
8. 20-tick settle.
9. `beats`. The take fails when the client tick passes the recording start tick plus `maxTicks`. A `mark` beat stores its tick relative to the recording start.
10. All keys released.
11. 20-tick settle.
12. Recording stops, then the live capture. Evidence is checked against the events between the start and stop ticks, the assertions are read again and judged, and the golem proximity check is evaluated.

A take with missing evidence, a failed assertion, a proximity violation or a timed-out beat is shot up to three times. An error inside a take fails that take and the batch moves to the next one. This covers fixture errors (`ADAPT_QA ERROR`), vanilla command errors (raised as `AssertionError` by the RCON client), bridge rejections and a missing replay. The batch stops when the client bridge fails to answer two state requests in a row, or on Ctrl-C.

The bridge answers a command with HTTP 504 when the client does not take it within five seconds, which happens to the first `replay-open` after a batch of recordings while the client is still saving the last replay. The observer export then waits up to `OPEN_RETRY_SECONDS` (30 s) for `/export-status` to report the replay open and sends `replay-open` once more when it is not, then waits for the replay to load as usual. A rejection (HTTP 400) is never resent. `disconnect` after an export is handled the same way, with a 10 s wait.

The observer export opens the replay, waits for it to load, warms up for `WARM_UP_SECONDS` (6 s), exports from replay tick `START_TICK` (10) at 1920x1080 and 30 fps as H264 at 40 Mbps, and each export may take up to `EXPORT_TIMEOUT` (1800 s). A following camera exports as described under Following cameras.

For Lapis Return, show 16 lapis before the first offer, leave the table open for the five-tick refund wait, then inspect the enchanted sword and final 16 lapis after closing. The chime and glow require an actual refund; a final count of 15 or 18 fails visual acceptance.

## World and plate

- A sheet plays on one world for all its entries, named by its top-level `world` key: `iris:adapt_demo` when the key is absent, or `minecraft:the_nether`. The actor, the opponent, and every lane go to that world; the opponent is parked in the server's main world as usual.
- Every server is created with `level-seed=78264193` in `server.properties`, so the Nether has the same terrain on every run.
- Iris world `adapt_demo`, pack `overworld`, seed `78264193`, created with `iris create name=adapt_demo type=overworld seed=78264193` only when the sheet plays on it. The pack is copied into `plugins/Iris/packs/overworld` without its `.git` and `.iris` folders, and the server restarts once before the world is created. World loading may take up to `WORLD_TIMEOUT` (600 s).
- The Nether is the server's own `minecraft:the_nether` dimension, loaded at server start. Paper has no `allow-nether` in `server.properties`; the switch is `misc.enable-nether` in `config/paper-global.yml`, `true` by default, and the studio leaves it on. `adaptqa demo world <key>` fails at once for a `minecraft:` world that is not loaded, instead of waiting for it like the Iris world.
- `adaptqa demo locate <radius> <step>` picks the plate origin in the world that `demo world` selected. It scans grid points `step` blocks apart within `radius` blocks of 0 0, nearest first, and returns the first origin whose footprint qualifies. The studio asks for 6144 256 in the Iris world and 1536 64 in the Nether (`LOCATE_GRIDS`).
- In the Iris world a background thread samples the footprint every 8 blocks through Iris's terrain service, which does not load chunks: every sample must be land, its surface biome key must contain `plains`, `meadow`, `grass`, or `savanna` (case-insensitive), and the sampled heights may span at most 4 blocks. For a candidate that passes, the command then reads the world at every sample and requires a grass block as the highest block below any leaves, which rules out water.
- In the Nether a background thread loads each candidate's chunks through the server and reads chunk snapshots. The plate's floor is the origin column's lowest solid block at or above the Nether's sea level (y 32, the top of the lava sea) with at least 40 air blocks above it (`NetherSurvey.HEADROOM`), so the plate's cleared space of `CLEAR_HEIGHT` (32) blocks lies in open air under the Nether's ceiling. That floor must be netherrack or soul soil, and the biome at the origin and at every footprint sample (every 8 blocks, at the floor's height) must be `minecraft:nether_wastes` or `minecraft:soul_sand_valley`, which keeps the fungus forests and the basalt deltas out. At least 80 percent of the samples need a solid block from 3 blocks below the floor up to the floor, so the plate rests on the ground, and at least 80 percent of the sampled blocks of the cleared space must already be air, so the plate stands in an open cavern rather than a carved room. No lava may be able to reach the plate: within 8 blocks of the footprint (`LAVA_MARGIN`, one more than lava spreads in the Nether), from the plate's top layer up to the ceiling, a lava block with air below it or beside it, or with the plate's cleared space there, rejects the site. That catches lava springs and lavafalls above or beside the plate even in freshly generated chunks, where they have not started to flow yet. Lava sealed in the rock stays where it is, and lava inside the footprint is overwritten by the plate, below the floor by its netherrack layers and above it by the cleared air, so none is left inside the footprint. The reply's biome is the vanilla biome key at the origin floor, such as `minecraft:nether_wastes`.
- While either scan runs the command replies `ADAPT_QA DEMO LOCATE PENDING <checked>/<total>` and the studio asks again every second, for up to `LOCATE_TIMEOUT` (600 s). The final reply is `ADAPT_QA DEMO LOCATE <x> <z> <biomeKey>`, or `ADAPT_QA ERROR` with the rejection counts and the most common origin biomes when no origin qualifies. - The `minecraft:soul_sand_valley` biome fills the air around the client with its ambient `ash` particles, and the evidence check counts every particle the client renders, so a Nether entry never expects `ash`.
- The located site is kept in `build/demo/site-cache.json` under the key `<world>:<seed>:<version>`, with the value `{"x", "z", "biome"}`. For the Iris world the version is the `version` field of `dimensions/overworld.json` in the pack source folder (`iris:adapt_demo:78264193:4013`); for the Nether it is the server version (`minecraft:the_nether:78264193:26.3`), so each world keeps its own site. A run whose key is in the file plates at that site without `demo locate`. A successful locate adds or replaces its key and keeps the other keys. All lanes share the file, and writes hold `build/demo/mux.lock`. An Iris pack without a `version` field is located on every run and never cached. Delete the file, or its key, to search again, for example after changing the locate criteria or editing the pack without raising its version.
- `adaptqa demo plate <x> <z>` places the plate at the located origin, with y one block above the median surface of a 3x3 sample grid (leaves ignored). In the Nether y is one block above the origin column's floor as defined for the locate, and the command fails when that column has none.
- The plate spans x -15..+15 and z -60..+10 around the origin: three layers of grass over dirt in the Iris world, three layers of netherrack in the Nether, cleared to air from the origin y through `CLEAR_HEIGHT` (32) blocks above it, 33 layers in all. `demo reset` and every `demo set` restore the top layer with the same material.
- North is -z. Yaw 180 faces north.
- The selected world has no day cycle, weather, mob spawning, or fire spread. Keep inventory is on, difficulty is Normal, and time is fixed at noon in the Iris world (the Nether has no world clock, so `demo world` leaves its time alone).
- Every `demo set` resets the gamerules that entries change: `fall_damage` false, `random_tick_speed` 3, and `mob_griefing` true, so a value set in one take's `pre` never reaches the next take. A take that needs fall damage opts in with `"pre": ["execute at {actor} run gamerule fall_damage true"]`.
- The console prints `[LOCATE] <x> <z> <biome>` with the search time, or with the cache file when the site comes from `build/demo/site-cache.json`.

## Sets

Each skill keeps its sets in its own provider, `bukkit/src/test/gameplay/fixture/java/art/arcane/adapt/gameplay/demo/sets/<Skill>Sets.java`, a class implementing `DemoSetProvider` (`skill()` returns the skill id, `sets()` its sets). A new provider is registered by adding it to `DemoSets.PROVIDERS` in `demo/DemoSets.java`, one line per provider. `demo set <name>` looks the name up across all registered providers.

Set names share one namespace across skills. When two providers define the same name, every `demo set` fails with `ADAPT_QA ERROR Duplicate demo set name <name>: provided by both <skill> and <skill>; set names must be unique across DemoSets.PROVIDERS`. Reuse another skill's set by its name instead of copying it.

`AgilitySets` holds `arena`, `runway`, `corridor`, `ladder`, `ledge`, `fence`, `pressure`, `sparring` (zombie), and `archery` (skeleton). Each set defines an actor start pose, a default observer camera pose, whether that camera follows the actor (`followCamera()`, false unless the set says otherwise), and optional sparring mobs. Most sets are `SimpleSet` records: name, actor start, camera, follow flag, sparring list, and a builder that places the set's blocks around the origin (`SimpleSet.OPEN_PLATE` places none). Builders use the block helpers in `DemoGeometry`: `fill` (a cuboid of one material), `fenceRow` (a connected fence line along x), and `ladder` (one ladder facing a given side).

A set that places blocks outside the space the plate restores (below the grass layer, or more than `CLEAR_HEIGHT` blocks above the origin) implements `DemoSet.clear` to remove them. Every `demo set` and `demo reset` calls `clear` on the previous set before it restores the plate. `SimpleSet` builds only inside that space and clears nothing.

`runway` is the open plate with a following camera: the eye stays 3 blocks east, 4.5 blocks south, and 1.2 blocks above the actor's body center, turned 33.7 degrees left of the actor's facing and pitched 12.5 degrees down, so a runner heading north stays large and in frame for the whole sprint.

`corridor` is two stone brick walls 20 blocks tall and 9 blocks long (z -4..+4), at x -1 and x +2, leaving a 2-block gap at x 0 and x 1. The actor starts at 0.5 0 0.5 facing north. The camera eye sits at 1.0 6.0 -17.5, 18 blocks north of the actor, facing south through the north opening and pitched 10 degrees up, so the whole climb and the fall stay in frame.

`pressure` is a walkway one block high and 3 wide (x -1..+1) from z -2 to z -26: 75 redstone lamps at y 0, each under a stone pressure plate at y 1, with a row of smooth stone slabs at z -1 and z -27 as steps. A triggered plate lights the lamp under it and the lamps next to that one, and the east side of the walkway shows the lit lamps to the camera; a plate hides the top of the lamp under it. The actor starts at 0.5 0 0.5 facing north. The camera eye sits at 14.0 7.0 -14.0 facing west and pitched 22 degrees down, so the whole walkway stays in frame.

`seaborne-shaft` is a flooded shaft 5 blocks wide (x -2..+2) and 6 long (z -7..-2), lined with prismarine bricks and lit by sea lanterns, with its water surface level with the grass. Its floor sits 8 blocks below the world's sea level (`World.getSeaLevel()`), and at least 8 blocks below the origin, so an actor on the floor has its eye at least 6.4 blocks below sea level. `demo set` fails when that floor would lie more than 24 blocks below the origin. The actor starts on the grass at 0.5 0 0.5 facing north and walks in. The following camera sits 1.6 east, 1 north, and 2.8 above the actor's body center, turned 122 degrees left and pitched 56 degrees down, so it looks back at the diver from inside the shaft. `clear` fills the shaft with dirt.

`NetherSets` holds the sets of the Nether skill, for sheets with `"world": "minecraft:the_nether"`. They are built mostly from blackstone, polished blackstone, soul soil, basalt, and netherrack. The sets with fire or lava (`nether-soulfire`, `nether-fire`, `nether-brawl`, `nether-lava`, `nether-strider`) contain nothing flammable, so the flames have nothing to burn. Every block sits on the plate's top layer or in the cleared space above it, so `demo reset` removes them all.

- `nether-soul`: a soul soil path 5 blocks wide (x -2..+2) from z +1 to z -30 in the top layer, curbed with polished blackstone bricks, with basalt posts at its far end. Following camera of `runway`.
- `nether-soulfire` and `nether-fire`: soul fire on soul soil, or fire on netherrack, 2 blocks north of the actor (0 0 -2), in a 3 by 3 ring of polished blackstone in the top layer. Fixed camera at 6.5 2.4 0.5 facing west.
- `nether-lava`: a lava pool 5 blocks wide (x -2..+2) from z -1 to z -16 in the top layer, rimmed with blackstone, with basalt posts at the far corners. The actor starts on the rim. Following camera of `runway`.
- `nether-quarry`: a face 5 blocks wide and 2 high right north of the actor: blackstone at z -1, basalt at z -2, netherrack at z -3. Fixed camera at 6.5 2.4 0.5 facing west.
- `nether-magma`: a 3 by 3 pad of magma blocks (x -1..+1, z -3..-1) in a 5 by 5 ring of polished blackstone in the top layer, right north of the actor. Fixed camera at 5.5 2.6 2.5, yaw 128.7, pitch 14.
- `nether-brawl`: the `nether-fire` hearth with a piglin sparring mob at 2.5 0 -2.0, east of the fire. Fixed camera at 5.5 2.8 3.5, yaw 144, pitch 14.8.
- `nether-blast`: a TNT block 3 blocks north of the actor (0 0 -3) on an obsidian pad 15 by 15 (x -7..+7, z -10..+4) in the top layer. The pad reaches past the blast radius of TNT, so the explosion leaves the plate whole. Fixed camera at 9.5 3.0 0.5, yaw 99.5, pitch 12.4.
- `nether-barter`: three piglin sparring mobs at -1.0 0 -1.5, 0.5 0 -2.0, and 2.0 0 -1.5, each 2.5 blocks from the actor, on a floor of polished blackstone bricks with gilded blackstone corners. Fixed camera at 8.5 4.0 -0.5 facing west, pitched 20.6 degrees down.
- `nether-skull`: a polished blackstone brick wall 7 blocks wide and 5 high (x -3..+3) at z -14 between basalt posts. Fixed camera at 9.5 3.5 -6.5 facing west, pitched 12.5 degrees down.
- `nether-strider`: the `nether-lava` pool with a strider sparring mob on the lava at 0.5 0 -2.5, within reach of the actor on the rim. Fixed camera at 7.5 3.5 1.5, yaw 116.6, pitch 15.6.
- `nether-wither`: wither roses on soul soil (x +2..+4, z -1..+1) in a ring of polished blackstone, east of the actor, who starts facing east (yaw -90). Fixed camera at 6.5 2.8 5.5, yaw 140.7, pitch 12.7.
- `nether-harvest`: a wither skeleton sparring mob at 0.5 0 -2.0 on a nether brick floor (x -2..+2, z -4..-1) with nether brick fence posts at its far corners. Fixed camera at 5.5 2.8 2.5, yaw 125, pitch 16.4.
- `nether-feast`: a crimson nylium bed (x -4..-2) and a warped nylium bed (x +2..+4), both from z -4 to z -2, each with one fungus and three roots, leaving the view straight north open. Fixed camera at 1.5 2.6 -7.0, yaw 8.1, pitch 9.6, facing the actor.

`kinetics-spire` is a stone brick column 3 by 3 and 50 blocks tall, with the actor on top at 0.5 50 0.5 facing north. `clear` removes the whole column. The spire and the 20-block `kinetics-tower` share a following camera 6 east, 1 north, and 1.5 above the actor's body center, turned 99.5 degrees left and pitched 13.9 degrees down, so the column stays behind the falling actor.

A set can also place the opponent client by overriding `opponentStart()` in its `DemoSet` (a `SimpleSet` always uses the default). The default puts the opponent 3 blocks south of the actor start, at the same height, facing north (yaw 180), toward the actor.

All poses are relative to the plate origin, except following camera poses. Camera poses give the eye position. Actor poses give the feet position. The export lowers a fixed camera's y by `PLAYER_EYE_HEIGHT` (1.62) to place the Flashback camera.

### Following cameras

A following camera pose is an offset from the actor, written in world axes:

- `x`, `y`, `z`: the camera eye relative to the actor's body center, which is the feet position plus half the player's current height: 0.9 standing, 0.3 while swimming. East, up, and south are positive.
- `yaw`: added to the actor's body yaw. 0 looks the way the actor faces, negative turns the view left, positive turns it right.
- `pitch`: the view pitch. Positive looks down.

`demo set` reports such a camera unchanged, with `"follow": true` added, and the take stores it the same way in the manifest. The observer export then writes a Flashback `TRACK_ENTITY` track instead of the fixed `CAMERA` track, with one keyframe at tick 0:

```json
{"type": "track_entity", "target": "<actor uuid>", "bodyPart": "BODY", "yawOffset": -33.7, "pitchOffset": 12.5,
 "positionOffset": [3.0, 1.2, 4.5], "viewOffset": [0.0, 0.0, 0.0], "roll": 0.0, "interpolation_type": "HOLD"}
```

`yawOffset` and `pitchOffset` are the pose yaw and pitch, `positionOffset` is the pose `x`, `y`, `z`, and `target` is the take's actor uuid. Flashback 0.43.6 re-applies the keyframe every frame: it takes the actor's interpolated position plus half its height and its body yaw, adds `positionOffset` without rotating it, adds `yawOffset` to the body yaw, uses `pitchOffset` as the pitch, and lowers the result by the viewer's eye height, so the pose is an eye position. `viewOffset` would be rotated with the view and stays zero. The export passes no initial camera for a following take, so Flashback starts from the replay viewer's pose, as for the pov angle.

The position offset does not turn with the actor, while the view does. A following camera suits takes where the actor keeps its heading, such as the runway sprints.

`demo actor <player>` puts the actor in survival with an empty inventory, no effects, full health and food, a hidden name tag, and teleports it to the set's start pose. `demo actor <player> opponent` does the same for the opponent client's player and teleports it to the set's `opponentStart()` instead. It then removes every entity inside the plate (x -15..+15, z -60..+10, from 3 blocks below the origin to the top of the cleared space) except players and the set's tracked sparring mobs, sets vanilla XP to level 0 with an empty bar, refills the air supply, clears fire and arrows stuck in the body, and resends the inventory to the client. Animals outside the plate stay.

`demo park <player>` puts the player in spectator mode at the spawn of the server's main world, away from the plate, and replies `ADAPT_QA DEMO PARK <player>`. An opponent stage parks the opponent after it joins and before every take that does not need it.

`demo give <player> <hotbar slot> <item> <count>` puts a Golemancy item (`crook`, `blank_core`, `core/<role>`, `blank_node`, `node/<type>`, `blank_rune`, `rune/<aspect>/<tier>`, `masterwork_heart`) into a hotbar slot, so an entry's `pre` does not hand-write its item data. `demo bind <player> <tag> <core>` binds the golem carrying the scoreboard tag `<tag>` to the player with the named core (`blank` or a role), the way the Animus ritual does, so an entry that is not about the ritual skips its minute of beats. `demo probe <player>` replies with the Golemancy nodes near the player (type, face, status, open tasks), the player's loaded golems, and the player's Golemancy adaptation levels, and logs the same line to the server log, which is how a take that does no work gets diagnosed. `demo set` first clears, for the studio's own players only (the studio actor and every `AQA`-prefixed player; no other player), the Golemancy roster (golems, lattice runes, servant channel) and the Golemancy adaptation preferences, and removes the nodes of those players inside the plate, which hands the node items back to their owners, and `demo actor` empties the inventory a moment later, so the runner polls `demo probe` after a `demo set` that reports `"cleared"` above 0 until the refunds are in the inventory and no golem is left.

`demo lumber scan <world> <x> <z> <radius>` loads the chunks around the column, runs the Lumber Core tree detector on every log, wood, and stem component in it, and logs one `ADAPT_QA LUMBER TREE` line per component with its blocks, footings, leaves and their persistence, touching blocks, building contacts, trunk columns, and the detector's verdict for each candidate base. `demo lumber dump <world> <x> <y> <z>` logs the component at that block layer by layer. `demo lumber node <player> <x> <y> <z> <radius>` places a Lumber Node for the player on top of that block and sets its work area radius. These commands probe how the detector judges generated trees, such as the trees of an Iris pack.

`demo sync <player>` resends the player's inventory to the client and replies `ADAPT_QA DEMO SYNC <player>`. Every take runs it after the `pre` commands, because a client can keep showing an empty hotbar while the server holds the item that `pre` gave.

## Sheets

`bukkit/src/test/demo/sheets/<skill>.json` maps every adaptation id of the skill in `bukkit/src/test/gameplay/adaptation-matrix.json` to an entry. The sheet must cover the matrix exactly. A `base` ledger row points at its entry by sheet name and entry id. Scenario files use the same entry fields (see Scenario files).

| Field | Meaning |
|---|---|
| `world` | Top level of the sheet, beside the entries, not inside one: `iris:adapt_demo` (the default) or `minecraft:the_nether`. Every entry of the sheet plays on that world. Any other value fails validation. See World and plate. |
| `set` | Set name. Required. |
| `level` | Adaptation level to claim. |
| `prerequisites` | Adaptations the claim requires, each `{"name": "<adaptation id>", "level": <level>}`, claimed in order before the entry's own claim. `set adaptation` refuses an adaptation until its required adaptations are learned. The skill comes from `adaptation-matrix.json`, so a prerequisite may belong to another skill. Validation reports a name outside the matrix, the entry's own id, and a level below 1. |
| `grants` | RCON commands run after the adaptations are cleared and before the claims. See Scenario files. |
| `claim` | `false` skips the claim of the entry's own adaptation. See Scenario files. |
| `assert` | Effect assertions read before and after the take. See Assertions. |
| `pre` | RCON commands run after the claim, before the settle. `{actor}` is replaced by the actor name and `{opponent}` by the opponent name. |
| `opponent` | `true` when the take needs the opponent client. Refused for now. See Opponent. |
| `plugins` | Additional server plugins required by this entry. Currently supports `["Gloss"]` for Insight. Missing packed jars stop preparation. |
| `povCapture` | `true` records the pov clip live from the actor's GPU framebuffer instead of from the replay. See Live framebuffer capture. `footage.py` forces it on. |
| `prelude` | Beats run before recording, usually a `look` or `lookAt` to aim. |
| `beats` | Recorded beats. Required and non-empty. |
| `expect` | `{"sound": ..., "particle": ...}` with at least one of the two, or `{"visual": "<what must be seen>"}` alone. See Visual-only takes. |
| `maxTicks` | Recording budget for the beats, counted from the recording start. Default 400. |
| `camera` | Observer camera override `{"x", "y", "z", "yaw", "pitch"}` in plate coordinates at eye height. With `"follow": true` the values are an offset from the actor, as for a following set (see Following cameras). |
| `skip` | Reason text. See Skips. |
| `allowClose` | Clip-second windows `{"from", "to", "reason"}` that excuse a bound golem inside 2.5 blocks of the actor, with the reasons `bind-ritual`, `frozen-gui` and `golem-errand`, each with a distance floor. See Take and clip checks. |

### Beats

Camera turns and cursor travel execute inside the client as single eased animations. The director waits for completion before the next action; an animation that remains active beyond four extra ticks fails the take.

| Verb | Fields | Behavior |
|---|---|---|
| `look` | `yaw`, `pitch`, optional `ticks` | Set the view angle, or ease toward it over 1–200 ticks using the shortest yaw turn. |
| `lookAt` | `offset: [x, y, z]`, optional `ticks` | Aim from the actor's eye at a plate-relative point; `ticks` eases the turn and waits before the next action. |
| `keys` | `hold`, `ticks` | Hold the keys for `ticks`, then release. |
| `press` | `hold`, `off`, `ticks` | Set `hold` keys down and `off` keys up with a lease of `ticks`, and continue immediately. |
| `tap` | `key`, `ticks` | Hold one key for `ticks` (default 2), then release. |
| `click` | `key` | Click `attack`, `use`, `swapHands`, `drop`, or `inventory` once. |
| `wait` | `ticks` | Wait client ticks. |
| `waitFor` | `sound` or `particle`, `timeout` | Wait until the event arrives. `timeout` defaults to 100 ticks. On timeout the take fails. |
| `command` | `text` | Run an RCON command. `{actor}` and `{opponent}` are replaced. |
| `hit` | `amount` | Damage the actor, credited to the nearest sparring mob when one exists. |
| `slot` | `index` | Select hotbar slot `index` (0 to 8), as the number keys do. |
| `window` | `action`, `slot`, `button` | Act on the open container screen. `click` clicks `slot` with `button` 0 (left, the default) or 1 (right), `shift` shift-clicks it, `drop` throws from it (`button` 0 one item, 1 the whole stack), `close` closes the screen, and `list` changes nothing. See Containers. |
| `anvilName` | `text` | Type `text` into the open anvil's name field. The renamed item appears in the result slot. See Containers. |
| `mark` | `name` | Store the current client tick under `name` (default `marker`), relative to the recording start. Pair composition aligns on the mark `trigger`. |
| `keybind` | `name` | Press the key binding with that translation key once, for example `key.adapt.open_skills`. Needs a player in the world; it also works while no screen is open. An unknown name fails the take. |
| `chat` | `text` | Send `text` as a command from the client; a leading `/` is optional. Needs a player in the world. |
| `point` | `widget`, `widgetPrefix` or `label`, or `x` and `y`; optional `ticks` (default 8) | Ease the drawn cursor to the centre of the first visible widget of the Adapt UI probe whose id equals `widget`, starts with `widgetPrefix`, or whose label equals `label`, or to `x`, `y` in GUI units, on any open screen. Fails when no widget matches. |
| `mouse` | optional `action` (`click`, `down`, `up`; default `click`), `button` (0 or 1) | Press, release or click a mouse button on the open screen at the cursor. The cursor must have settled. |
| `hold` | `ticks`, optional `button` | Press the mouse button, wait `ticks` client ticks, release it. |
| `screenKey` | `key`, optional `action` (`tap`, `down`, `up`) | Press a key on the open screen: `escape`, `enter`, `tab`, `space`, `left`, `right`, `up`, `down`, `backspace`, or one lowercase letter or digit. |
| `scroll` | `amount` | Scroll the open screen at the cursor. |
| `waitUi` | `screen`, or `widget`, `widgetPrefix` or `label`; optional `timeout` (default 100) | Wait until the Adapt UI probe shows the named screen and a matching widget. On timeout the take fails. |

Keys: `forward`, `back`, `left`, `right`, `jump`, `sneak`, `sprint`, `attack`, `use`, `swapHands`, `drop`, `inventory`.

`swapHands` is the swap item with off hand key (F by default): it swaps the selected hotbar item with the off-hand item. `drop` is the drop item key (Q by default): it throws one item of the selected stack. The game acts on these two once per key press, not while the key is held, so `click`, `tap`, `keys`, and `press` each act once when the key goes down, and holding it longer or sending it again while it is still held does nothing more. To act again, release the key first (`keys` and `tap` release it at their end, `press` when its lease runs out), or use another `click`.

Any beat of `look`, `lookAt`, `keys`, `press`, `tap`, `click`, `slot`, `window`, and `anvilName` may add `"actor": "opponent"` to drive the opponent client instead of the actor. `lookAt` then aims from the opponent's eye. `keys` and `tap` still count their ticks on the actor's client, which is the recording clock, and `wait`, `waitFor`, `command`, and `hit` always belong to the actor.

Validation rules:

- `keys` and `press` need a non-empty `hold`.
- `ticks` on `keys`, `press`, and `tap` is an integer from 1 to 200.
- `off` is only allowed on `press`.
- `tap` keys must be in the key list. `click` takes `attack`, `use`, `swapHands`, `drop`, or `inventory`.
- `waitFor` needs a sound or particle. Its `timeout` is an integer of at least 1.
- `slot` needs an `index`, an integer from 0 to 8.
- `window` needs an `action`: `list`, `click`, `shift`, `drop`, or `close`. `click`, `shift`, and `drop` need a `slot`, an integer of at least 0, and take an optional `button` of 0 or 1. `list` and `close` take neither.
- `anvilName` needs a `text` of 1 to 50 characters.
- `actor`, when present, must be `opponent`, only on the verbs listed above, and only in an entry with `"opponent": true`. `{opponent}` in `pre` or in a `command` beat also needs `"opponent": true`.

The beats `mark`, `keybind`, `chat`, `point`, `mouse`, `hold`, `screenKey`, `scroll`, and `waitUi` act on the actor's client and are only checked for a known verb at validation time. The cursor of `point`, `mouse` and `scroll` is the bridge's own drawn cursor, so it works on any screen, not only container screens, and the desktop mouse is never touched. `cursor` operations on a container screen still check the container id.

### Opponent

An entry with `"opponent": true` (and its beats with `"actor": "opponent"` or `{opponent}` in a command) records only on an opponent stage, which `footage.py --opponent` and `footage_worker.py --opponent` start. Without the switch such a row stays `pending` with `needs the opponent stage`; with it, a row without the opponent stays `pending` with `needs the online stage`. Sparring mobs remain the default for effects that need a second target.

The filmed account is always the account of the lane client copy. Only the opponent is an offline account, so the stage runs offline (`online-mode=false`, no `.adapt-footage` marker, which the fixture always accepts on an isolated loopback server) and the actor's skin comes from the cache an online stage exported (see Actor):

1. Before anything is built, `Studio.start(..., opponent=True)` takes `build/demo/skin/<actor>.json`, or the only file there when the actor is not known yet. No file, or several, stops the start with `No cached skin ...` or `Several cached skins ...`, and the rows stay queued. A row is never recorded with a default skin.
2. The skin file is copied to `plugins/AdaptGameplayFixture/studio-skin.json` before the first boot. The fixture then sets that `textures` property on the profile at `AsyncPlayerPreLoginEvent`, only for the player the file names, only when that player has no `AQA` prefix, and only while no other studio actor has been claimed, so every client draws the actor's own skin.
3. After the actor joins, the studio requires the actor to be the player the skin file names, then polls the bridge every `SKIN_POLL` until `skinLoaded` is true and `playerSkinUrl` (the texture URL of the client's own player skin) ends in the texture hash of the cached skin, for up to `SKIN_TIMEOUT` after the connection. Otherwise the start stops with `does not wear the staged skin ...; not recording with another skin`. A restage checks again.
4. The opponent client is a second copy of the source instance, `AdaptFootage-<lane>-opponent` (title `Adapt Footage <lane> Opponent`), made the same way with its own bridge port, token and output folder `opponent/`, hidden and muted, and watched by the lane's watchdog. It is the only copy launched offline: `open -g -j -n -a "Prism Launcher" --args --launch AdaptFootage-<lane>-opponent --server 127.0.0.1:<port> --offline AQAOpponent`. `launch_command` refuses `--offline` for any other copy or a name without the `AQA` prefix. After it joins as `AQAOpponent` the studio fits its window, parks it, and sets `opponent_bridge`.
5. Each take sends `demo actor AQAOpponent opponent` when the entry needs the opponent and `demo park AQAOpponent` otherwise. A restage rejoins both clients; a lane never switches between an online and an opponent stage.

`agility-kip-up` is the reference entry: the opponent aims at the actor in the prelude, walks up with `press forward`, hits with `click attack`, and the actor jumps right after the hit.

### Containers

`window` and `anvilName` act on the screen the client has open, so the take opens it first: aim at the block (crafting table, anvil, chest), `click` `use`, and `wait` 5 ticks before the first `window` beat. The bridge rejects a `window` beat when no container screen is open, and an `anvilName` beat when no anvil screen is open or the anvil's first slot is empty. A rejection fails the take, so `{"verb": "window", "action": "list"}` also checks that the container opened.

Slot clicks, shift-clicks, and drops move a visible cursor to the slot over 2–6 ticks according to distance, pause for one tick, then act and allow two ticks for the result. Budget up to nine extra ticks per slot action in `maxTicks`. Cursor movement uses GUI coordinates and leaves the desktop mouse alone. Hover highlights, tooltips, and carried items use the same cursor, which is drawn into live POV captures. The bridge rejects cursor and slot actions when the expected container ID has changed. Replay-only footage still omits the inventory screen.

`window` with `action: hover` moves to `slot` without clicking and holds for 12 ticks so its tooltip can be read (allow up to 18 ticks total). `action: button` uses `index` for an available enchanting offer (0–2) or visible stonecutter recipe, moves to its button, then invokes the actual screen click (allow up to nine ticks). Bridge state lists available button centers under `container.controls`; an unavailable control fails before input.

`window` with `action: recipe` and `name` selects a crafting recipe by its displayed output name. It opens the recipe book, selects all recipes, types into its search field, and clicks the matching visible recipe with the same eased pointer. Ingredients must already be in the inventory. The beat requires the named result to appear within 40 ticks and fails if the control is missing, ambiguous, or the container changes. Allow up to 50 ticks for the control interactions before the result wait.

The hidden 26.4 client exposes crafting slots without recipe book controls. For Iron Pickaxe, Iron Helmet and Bow, the recorder checks the grid is empty and counts the ingredients before it clicks. It places one item at a time, returns leftovers to their source slots and checks the result name before taking it. The capture time allowance includes these clicks.

The `slot` of a `window` beat is the open menu's slot number, not the inventory index. The menu of a block lists the block's own slots first, then the 27 inventory slots, then the 9 hotbar slots:

| Screen | Slots |
|---|---|
| Crafting table | 0 result, 1 to 9 the grid row by row from the top left, 10 to 36 inventory, 37 to 45 hotbar (hotbar slot `n` is `37 + n`) |
| Anvil | 0 and 1 inputs, 2 result, 3 to 29 inventory, 30 to 38 hotbar (hotbar slot `n` is `30 + n`) |

A left click picks up a stack or puts the carried stack down, and a right click with a carried stack puts down one item. A furnace from 8 cobblestone in hotbar slot 1 of a crafting table: `click` slot 38, `click` slots 1, 2, 3, 4, 6, 7, 8, and 9 with `button` 1, `click` slot 38 to put the rest back, `wait` 5 ticks, then `shift` slot 0 to move the furnace into the inventory.

An anvil rename costs levels, so give some in `pre` (`xp add {actor} 5 levels`). Move the item into slot 0 (`shift` its inventory slot), `wait` 5 ticks, then `anvilName`: the anvil screen sets the name field back to the item's own name whenever slot 0 changes. Take the result with `shift` slot 2.

Every bridge reply carries `selectedSlot`, `inventory` (the non-empty player inventory slots as `index`, `item`, and `count`, with the hotbar at 0 to 8), and `container`: the open container's `id`, every slot's `index`, `item`, and `count`, and the `carried` stack, or null when no container screen is open.

### Live framebuffer capture

Flashback replays do not record open screens, so a pov clip exported from the replay never shows a crafting grid, a chest, an anvil, a merchant's trades, or any other container screen. An entry that needs a screen or player-local effect sets `"povCapture": true`. Its pov clip comes directly from the hidden client's GPU framebuffer while the take runs, including its actual screen, HUD, shaders, and effects. The observer clip still comes from the replay.

- The bridge verb `capture` with `action` `start` takes `path`, `ffmpeg`, `width`, `height`, and `fps`, and starts the given ffmpeg reading raw RGBA frames of the main render target from its standard input and writing an H264 MP4 at 40 Mbps with `h264_videotoolbox`, or with `libx264` when that ffmpeg lists no `h264_videotoolbox`. The actual render target must match `width` and `height`; a mismatch rejects capture before encoding. `capture` with `action` `stop` closes the input, waits up to 10 s for ffmpeg to finish, and fails when ffmpeg exits with an error. `start` is refused while a capture runs or an export is queued or running, `stop` when no capture runs, and `replay-open` and `export` are refused while a capture runs.
- The studio starts it right after the recording starts, with `path` `intermediate/<id>-pov-live.mp4` in the output folder, the `--ffmpeg` tool, 1920x1080, and 30 fps, and stops it right after the recording stops. The console then prints `[CAPTURE] <id> <frames> frames in <seconds> s (<rate> fps), source <width>x<height>`, where the source is the size of the render target the frames came from.
- Frames are paced by the wall clock: each 1/30 s slot gets at most one frame, taken from the first frame the game renders in it. While a capture runs the client renders at up to twice the capture rate (60 fps) and is never throttled as idle; the configured frame limit returns when the capture stops.
- Toasts are cleared at the start and on every frame while a capture runs, so neither Flashback's `Started recording` toast nor advancement or recipe toasts reach the clip; a replay export never shows them either.
- Every bridge reply carries `capturing`, `captureFrames`, `captureSeconds`, and `captureSource`: the running capture's frames written so far, seconds since it started, and render target size, or the last finished capture's values.
- The export encodes the live file to the pov WebM as usual, after cutting the first 0.5 s so it starts where the replay export starts.

The capture is real time. A slot in which the client renders no frame (a stall, a loaded machine, other lanes exporting) is missing from the clip, so the clip plays slightly short and fast instead of freezing, and the frame count and rate on the `[CAPTURE]` line show how close it came to 30 fps. The clip has no game sound. Keep the client hidden rather than minimizing it; actual iconification limits rendering to 10 fps. Recording requires no visible desktop window.

## Hidden client input

Authorized held attack input follows vanilla block-breaking logic even when the studio client has not captured the desktop mouse. The bridge bypasses only the mouse-grab condition for an active attack lease; GUI, item-use, target, and survival checks still apply. Synthetic interactions count as client activity to prevent idle throttling. Bridge state exposes `mouseGrabbed` and `bridgeAttackActive` for verification. The desktop cursor remains under user control.

## Evidence

- A name without a namespace means `minecraft:`, so `cloud` matches `minecraft:cloud`. Names must match exactly after that.
- Sounds count when the client plays them between the start and stop ticks.
- Particles count only when the client rendered them. The particle must appear in the pov view.
- The manifest detail reads `sound=<found> particle=<found>`. An expectation that is not set reads `n/a`.

## Visual-only takes

An adaptation that plays no sound and spawns no particle, but whose effect is visible on screen (movement, blocks, entities), gets `expect.visual`, a text naming what the clips must show:

```json
"expect": {"visual": "The actor is launched forward and lands 8 blocks ahead."}
```

- `visual` must be a non-empty string and cannot be combined with `sound` or `particle`.
- The take passes the evidence check without any event. A timed-out beat or a take error still fails it.
- The manifest keeps the text in `visual`, the evidence detail reads `visual-only: <text>`, and the console prints it on the `[TAKE]` line.
- Nothing checks the footage automatically. Whoever runs the batch confirms from frames of both clips that the text is true, and reshoots the id or turns the entry into a skip when it is not.

An adaptation with a sound or a particle uses `sound` or `particle`, even when its effect is also visible. An adaptation with nothing visible gets a skip.

## Skips

Use a skip entry with only a reason when no visible proof can be recorded. Passive effects can instead use a controlled comparison: Marathoner records two matched sprints with the real hunger HUD, and Polymath records equal sword hits with measured skill XP. Their fixture prepares matched starting state before each pass and labels the measured sidebar as `Demo comparison`.

A skip entry needs no `set`, `beats`, or `expect`, and cannot carry beats. The manifest records it with status `skipped` and the reason as its detail. It has no replay and is never exported.

## Take and clip checks

Three checks keep a golem from filling the camera's view and keep a broken or oversized clip from reaching the finals.

**Golem proximity.** While a take records, the runner sends `adaptqa demo near <actor>` every 5 ticks (`SAMPLE_TICKS`), from the recording start through the closing settle, so the first half second of the clip is sampled too. The fixture answers `ADAPT_QA DEMO NEAR nearest=<blocks>` with the distance from the actor to the nearest bound golem of the actor (two decimals, `none` when no golem is loaded); `demo probe` carries the same `nearest=` field in its header. `ProbeFormat.java` is the one source of both formats, and `test_proximity.py` reads it to prove the studio's patterns match. Samples are dated in clip seconds (`(tick - start tick - START_TICK) / 20`), and samples before the clip starts are ignored.

- The closest sample is stored in the manifest as `min_golem_distance` with its clip second as `min_golem_time` (both null when the take has no golem; the earliest sample wins a tie) and printed on the take's console line as `min_golem_distance=2.50 at 12.5s`.
- A sample under 2.5 blocks (`LIMIT_BLOCKS`, compared after rounding to two decimals) fails the take with `golem 1.40 blocks from the camera at 12.5 s, closer than 2.5`, and the take is shot again like any other failed take.
- An entry may excuse a stretch of clip seconds with `"allowClose": [{"from": 1.0, "to": 4.5, "reason": "bind-ritual"}]`. The only reasons are `bind-ritual` (the Animus ritual needs the golem within 3 blocks) `frozen-gui` (a Golem GUI beat with the golem frozen or on Stay at 2.5 to 3 blocks) and `golem-errand` (a working golem walks past the actor, such as the angler to its home chest). A window never excuses a golem closer than its floor: 2.0 blocks for `bind-ritual` and `golem-errand`, 2.4 for `frozen-gui` (`ALLOW_FLOORS`). `from` is 0 or more and `to` is later than `from`; any other reason or range is a validation problem.

**Corrupt frames.** The verify step (see Verify and review) decodes each clip at 8 frames per second (`SCAN_FPS`) at 192x108 and a frame fails when saturated green (green 180 or more with red and blue at most 100) covers more than 3% of it. The row then fails with the first hit. Two things produce this colour: VP9 corruption bars, and the green health bar of an owner-only golem label scaled up when a golem stands at the camera; the second is a choreography defect the proximity check also catches.

**Size cap.** A clip over 25,000,000 bytes (`MAX_CLIP_BYTES`) is encoded again from its source at the next CRF of 27, 30, 33, 36 and 39 until it fits; a clip that fits at none of them fails.

## Golemancy media

Crafting-recipe images, infusion images, and structure diagrams for the Golemancy page are rendered from the real default configuration and the Minecraft client jar, not drawn by hand. No clip is recorded and no client starts.

```
./gradlew exportGolemancyMedia
python3 bukkit/src/test/demo/media_render.py --recipes build/demo/golemancy-media/recipes.json --client-jar "<client jar>" --out build/demo/golemancy-media
```

- `exportGolemancyMedia` runs the JUnit test `GolemancyMediaExportTest`, tagged `media-export`, which `./gradlew test` skips. It writes `build/demo/golemancy-media/recipes.json` from the default `ConfiguredShapedRecipe` fields of the Golemancy adaptation configs, `InfusionRecipe.defaults()`, and the default `requires` of the 19 adaptations. Each custom `golemancy:` item is built through `GolemItems`, so its name, base material, and firework-star tint are the ones the plugin uses. `GolemancyMediaCatalogTest` runs in the normal test task and checks that every recipe field of the adaptation configs is exported and that the adaptation ids match `adaptation-matrix.json`.
- `recipes.json` holds `items` (custom items: `name`, `base`, `tint`, `tier`), `recipes` (`id`, `result`, `yield`, `pattern`, `key`), `infusions` (`id`, `center`, `pedestals`, `result`, `essenceLevels`, `durationTicks`), and `adaptations` (`id`, `name`, `requires` as `{id, level}`).
- `--client-jar` defaults to `~/Library/Application Support/PrismLauncher/libraries/com/mojang/minecraft/26.2/minecraft-26.2-client.jar`. `--recipes` defaults to `build/demo/golemancy-media/recipes.json`. A missing file, a malformed `recipes.json`, or an item without a texture exits 2 and names the problem.
- Output: `recipes/<recipe id>.png` (the vanilla crafting table: a 3x3 grid, the arrow, the result slot with its yield, and a caption with the result name), `infusions/<infusion id>.png` (the center item on a lodestone, the four pedestal items on chiseled copper at N, E, S, and W, an arrow to the result, and a caption with the essence levels and duration in seconds; the pedestal items are drawn in their listed order, though the plinth accepts them in any order), and `diagrams/` with `animus-plinth-top.png`, `animus-plinth-view.png`, `golem-builds.png`, `node-on-chest.png`, and `prerequisite-tree.png`.
- Everything is drawn at a 4x nearest-neighbor pixel scale on the vanilla GUI panel (cropped from `textures/gui/container/crafting_table.png`), except `node-on-chest.png`, whose chest is drawn at 8x so the node decal stays legible. Block icons in slots and diagrams are rendered straight from the texels at that scale rather than scaled up from a 16x16 icon. The same input gives byte-identical PNGs.
- Item icons: the texture in `textures/item` when there is one; otherwise a GUI-style isometric cube from `textures/block` (top 100%, left 80%, right 60%); chests from the entity textures (`entity/chest/normal.png` and `copper.png`: lid, base, latch, and front, top, and side regions on a 14x14x14 box, with the front on the left face as in the inventory icon); the shield from its entity face; tags (`#logs`, `#saplings`) as `oak_log` and `oak_sapling`. `media_textures.py` keeps the override tables (`SPRITES`, `CUBES`, `CHESTS`, `TAG_MEMBERS`) for models that are not plain cubes. Custom items render from their base material, firework-star cores tint the overlay layer with the configured color, and every custom item gets a faint purple glint.
- `node-on-chest.png` draws the work area of a new node, `NodeRecord.DEFAULT_RADIUS` (2), as the block-aligned box around the block in front of the node's face, the way `NodeArea.center` places it. The three far edges and the six outline edges are drawn behind the chest and the three edges that meet at the corner nearest the viewer in front of it. `SKILL_NAMES` in `media_diagrams.py` keeps the canonical casing of skills outside the catalog in the prerequisite tree notes (`TragOul`).
- `animus-plinth-view.png` is an axis-aligned three-quarter view (north up, east right), not a 45-degree isometric one, so the pedestals sit on the screen axes with the empty ground block between each pedestal and the lodestone visible, as in `animus-plinth-top.png`; `golem-builds.png` is a front elevation so the iron golem's arm row runs left to right.
- The vanilla builds in `golem-builds.png` come from the 26.2 server's block patterns: a snow golem is two snow blocks with a pumpkin on top, an iron golem a row of three iron blocks with one below the middle and the pumpkin above the middle, and a copper golem a copper block with a pumpkin on top.
- Tests: `tests/test_media_render.py` builds a small fake jar, so they do not read the real client jar.


### Alternate takes on an isolated stage

These files reuse the ability IDs in the main manifest. Load one file at a time with `choreography.build_entry` and keep each variant in a separate output folder. Pass the second hidden client to `HiddenTake` as the observer for a side view. Omit the observer for first person. Run each case on a fresh fixture or clear the actor's cooldowns, preferences and mutations between cases.

| Take | Camera | What to check |
| --- | --- | --- |
| [Skyrunner](isolated/agility.json) | Side | Release forward on the air jump. The counter increases and the runner travels at least three more blocks. |
| [Chalk Line](isolated/architect.json) | First person | Move the straightedge to the off hand. Click the last point five times. All five positions fill and no planks remain. |
| [Temporal Echo and the two holds](isolated/chronos.json) | Side | Watch the shade follow a hit. Compare the rooted target in Frozen Moment with the suspended arrows in Stasis Field. |
| [Temporal Echo with a clock](isolated/chronos-return.json) | Side | Watch the husk leave the white tile, then return to the original hit position. |
| [Time in a Bottle](isolated/chronos-bottle.json) | Side | Keep the full 320-tick prelude for Instant Recall. Check that each of the three casts spends exactly 180 stored seconds. |

The client records the action and the server checks its result. The `expect.visual` text describes what to look for during review. To rebuild the local index after replacing a clip and its receipt in `clips.json`, run `python3 film_library.py <library> <manifest.jsonl>` from this directory. This verifies the listed files and refreshes `coverage.tsv`, counting each ID once across alternate takes.

Open `index.html` locally. **Previous** and **Next** cycle through the filtered results. For a mutation, **Read the guide** opens that lead and partner, and **All mutations** opens the [full directory](https://docs.volmitsoftware.com/adapt/mutation-abilities). The index links to `Stealth highlights.mp4`, `Stealth comparison.mp4`, `Chronos repayments.mp4` and `Mutation videos.xlsx` when those files are in the library folder.

### Kinetics and Insight without Gloss

The three [isolated Kinetics takes](isolated/kinetics.json) use a second client in spectator mode. Load each entry with `choreography.build_entry` and pass the observer to `HiddenTake`. These takes use the same IDs as the Gloss demonstrations in `sheets/kinetics.json`. Keep them separate when preparing the manifest.

The [isolated Insight take](isolated/discovery.json) uses the Adapt client in first person without Gloss. Load it separately from `sheets/discovery.json` with `choreography.build_entry` and use `HiddenTake` without an observer. Keep the cow in view for 215 ticks so the ten-second inspection cooldown expires before the player looks at the pig. Check that the label switches and clears when the player turns away. The server should count both inspections.

Breachwright and Quake Guard sample attributes before impact, during the effect and after recovery. The actor starts six blocks over a stationary cow for both drops. Charge Lance repeats a sprint from the same starting position before and after learning level five. The scoreboard stores the health lost on each hit in hundredths. The Gloss demonstrations also check how the inspection overlay looks.
