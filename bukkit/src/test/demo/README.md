# Adapt demo studio

Records Adapt gameplay and UI clips with real Minecraft 26.1 clients on isolated Paper 26.4 stages. Every take plays on one of the natural sites of a frozen world template. The actor is always Magic_Psycho and the opponent Psycho_Magic. The recorder builds a queue of jobs from the scenario files, records them on parallel stages, checks each take against its evidence and assertions, and writes receipts and clips.

Run everything from `bukkit/src/test/demo` with `/opt/homebrew/bin/python3.14`. After a crash run `python3.14 -m recorder clean`; the next `run` returns the jobs of dead processes to the queue.

## Commands

| Command | What |
|---|---|
| `python3.14 -m recorder run --lanes <n> [--observers <n>] [--opponents <n>] [--skills a,b] [--ids id ...] [--populations ...] [--tag <tag>] [--retry-failed]` | Build the queue and record it on `<n>` stages. |
| `python3.14 -m recorder status` | Queue counts per status and population. |
| `python3.14 -m recorder publish [--upload]` | Assemble the library from the receipts and encode WebMs. |
| `python3.14 -m recorder clean` | Destroy every registered stage and lane whose owner process is gone. |
| `python3.14 -m recorder.world verify` | Re-hash the site template against its manifest. |
| `python3.14 -m recorder.world audit` | Camera audit of every site on a disposable template clone. |
| `python3.14 sites.py report` | Every corpus entry with its site, viewpoint and site problems. |
| `python3.14 sites.py sha` | `sitesSha256` of the site files, which the fixture jar must match. |
| `python3.14 scenario_lint.py --population <p> --skill <s>` | Lint one scenario file. |
| `python3.14 -m unittest discover -s tests` | Recorder unit tests. |

Global options go before the command: `--queue <file>` (default `build/demo/queue.jsonl`) and `--out <folder>` (default `build/demo/takes`). Parallel runs need different `--tag`s.

## Environment

| Variable | What |
|---|---|
| `ADAPT_DEMO_SERVER_JAR` | Adapt plugin jar the stages load. |
| `ADAPT_DEMO_FIXTURE_JAR` | Gameplay fixture jar, built by `./gradlew :bukkit:gameplayFixtureJar`. Its `sitesSha256` must equal `sites.py sha`, or the stage is torn down with `rebuild the fixture jar`. |
| `ADAPT_DEMO_CLIENT_JAR` | Adapt Fabric mod for modded lanes. |
| `ADAPT_DEMO_BRIDGE_JAR` | Client bridge, built by `bukkit/src/test/client/ui/build_bridge.py`, with `bridge.json` beside it. |
| `ADAPT_DEMO_QUIET_AGENT` | Java agent that keeps clients hidden, unfocused, muted and off the cursor. |
| `ADAPT_DEMO_MULTIPLEXOR` | Multiplexor workspace. Defaults to `ServerMultiplexor` beside the checkout. |
| `ADAPT_DEMO_SKIN` | Skin cache folder for the studio accounts. |

## Stages and lanes

Each lane group runs in its own process with its own stage: an isolated Paper 26.4 server named `adapt-demo-<tag><n>-paper-26-4`, created through the Multiplexor on an APFS clone of the template, plus one actor client and optionally an observer and an opponent client. The registry `build/demo/stages.json` names every stage and lane with its owner process; `clean` removes the ones whose owner is gone and never touches an instance the registry does not name.

A stage refuses to start when its template manifest differs from the frozen one or when the fixture's site files are stale. Stage gamerules and the Adapt XP and HUD keys are written before the first start.

## Queue

`run` rebuilds the queue from the scenario files each time. Every recordable entry becomes one job per take its `shot` asks for: `pov` an actor job, `observer` one observer job per view, `both` all of them. The site and viewpoint are resolved when the job is built. Entries that cannot be queued print as `not queued: <file> <key>: <reason>`. Jobs already in the queue keep their status.

A stage takes jobs on its current site first, so takes on one site record back to back. A job gets three recorded attempts; load retakes, crashes and lane identity faults do not count against it. `site dirty` or `site drift` from the fixture returns the job untried and rebuilds the stage from the template. Failed jobs stay failed until `--retry-failed`.

## Output

`<out>/<job id>/receipt.json` for every job, `<out>/<job id>/<job id>.mp4` on a pass, and per attempt `attempt-<n>/` and `control/`. The receipt's `site` block names the site, viewpoint, how it was chosen (`by`), origin, time, weather, gamma and whether the HUD was shown. `build` names the jars and the template manifest.

## Lint

`scenario_lint.py` checks scenario shape, beats and choreography. The site rules come from `site_lint.py`:

| Rule | Rejects |
|---|---|
| L22 | Commands that build boxes or sculpt terrain on a site. |
| L23 | A `site`, `view`, `time` or `weather` field that does not resolve, or a `view` that contradicts the viewpoint the site assigns the set. |
| L24 | Assertion selectors that are not the actor or a tagged entity. |
| L25 | Absolute coordinates or console-relative positions instead of positions relative to the actor or the set origin. |

`python3.14 check.py <file> <population> [key ...]` runs shape and lint over one file or some of its entries.

## Scenario files

A scenario entry is the same object as an entry of a sheet (see Sheets), with these differences. `scenarios/ui/<flow>.json` is read as one entry; `scenarios/upgrades/<skill>.json` and `scenarios/abilities/<lead>.json` hold one entry per key.

| Field | Meaning |
|---|---|
| `assert` | List of assertions (see Assertions). A take without one cannot pass. |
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

1. `adaptqa demo set <set> <site> [view=<viewpoint>] key=<source>#<key>`. The reply names the site, viewpoint, how it was chosen, the origin and world, and the actor and camera poses. `site dirty` or `site drift` stops the take and rebuilds the stage.
2. Time and weather from the entry's `time` and `weather` fields; a day take sets neither.
3. Gamma 1.0 for night and Nether takes, 0.5 otherwise. Adapt's XP lines and HUD widgets are off unless the clip is about them (ui entries, `interest` naming `hud`, `levelUp` takes).
4. `demo actor`, `demo sparring`, clear adaptations, the entry's `grants`, each of the `prerequisites`, then the adaptation at `level` (not for `"claim": false`). Every claim reply must carry Adapt's success colour; any other reply stops the preparation with `The claim of <name> at level <level> was refused: <reply>`.
5. The start pose, run in the set's world at the origin, then the `pre` commands.
6. `adaptqa demo sync <actor>`, a settle, `prelude` beats, and the assertions are read.
7. Capture starts, a settle, the `beats`. The take fails when the client tick passes the start tick plus `maxTicks`.
8. All keys released, a settle, capture stops. Evidence is checked against the events of the take, the assertions are read again and judged, and the golem proximity check is evaluated.

## Sites

The site files live in `bukkit/src/test/gameplay/fixture/resources/demo-sites/`, and `sites.py` reads the same files as the fixture. Each site names the sets it hosts, its viewpoints, and the viewpoint it assigns each set. `world.json` names the frozen template (`build/demo/world/26.4-5015990014399265665`); do not rebuild or redress it. An entry names its set and may name a `site` and a `view`; without a `site` the recorder picks the site that hosts the set.

## Sets

Each skill keeps its sets in its own provider, `bukkit/src/test/gameplay/fixture/java/art/arcane/adapt/gameplay/demo/sets/<Skill>Sets.java`, a class implementing `DemoSetProvider` (`skill()` returns the skill id, `sets()` its sets). A new provider is registered by adding it to `DemoSets.PROVIDERS` in `demo/DemoSets.java`, one line per provider. `demo set <name>` looks the name up across all registered providers.

Set names share one namespace across skills. When two providers define the same name, every `demo set` fails with `ADAPT_QA ERROR Duplicate demo set name <name>: provided by both <skill> and <skill>; set names must be unique across DemoSets.PROVIDERS`. Reuse another skill's set by its name instead of copying it.

`AgilitySets` holds `arena`, `runway`, `corridor`, `ladder`, `ledge`, `fence`, `pressure`, `sparring` (zombie), and `archery` (skeleton). Each set defines an actor start pose, a default observer camera pose, whether that camera follows the actor (`followCamera()`, false unless the set says otherwise), and optional sparring mobs. Most sets are `SimpleSet` records: name, actor start, camera, follow flag, sparring list, and a builder that places the set's blocks around the origin (`SimpleSet.OPEN_PLATE` places none). Builders use the block helpers in `DemoGeometry`: `fill` (a cuboid of one material), `fenceRow` (a connected fence line along x), and `ladder` (one ladder facing a given side).

A set that places blocks implements `DemoSet.clear` to remove them. Every `demo set` and `demo reset` calls `clear` on the previous set, and the fixture reports `site dirty` when a site no longer matches the template.

`runway` is open ground with a following camera: the eye stays 3 blocks east, 4.5 blocks south, and 1.2 blocks above the actor's body center, turned 33.7 degrees left of the actor's facing and pitched 12.5 degrees down, so a runner heading north stays large and in frame for the whole sprint.

`corridor` is two stone brick walls 20 blocks tall and 9 blocks long (z -4..+4), at x -1 and x +2, leaving a 2-block gap at x 0 and x 1. The actor starts at 0.5 0 0.5 facing north. The camera eye sits at 1.0 6.0 -17.5, 18 blocks north of the actor, facing south through the north opening and pitched 10 degrees up, so the whole climb and the fall stay in frame.

`pressure` is a walkway one block high and 3 wide (x -1..+1) from z -2 to z -26: 75 redstone lamps at y 0, each under a stone pressure plate at y 1, with a row of smooth stone slabs at z -1 and z -27 as steps. A triggered plate lights the lamp under it and the lamps next to that one, and the east side of the walkway shows the lit lamps to the camera; a plate hides the top of the lamp under it. The actor starts at 0.5 0 0.5 facing north. The camera eye sits at 14.0 7.0 -14.0 facing west and pitched 22 degrees down, so the whole walkway stays in frame.

`seaborne-shaft` is a flooded shaft 5 blocks wide (x -2..+2) and 6 long (z -7..-2), lined with prismarine bricks and lit by sea lanterns, with its water surface level with the grass. Its floor sits 8 blocks below the world's sea level (`World.getSeaLevel()`), and at least 8 blocks below the origin, so an actor on the floor has its eye at least 6.4 blocks below sea level. `demo set` fails when that floor would lie more than 24 blocks below the origin. The actor starts on the grass at 0.5 0 0.5 facing north and walks in. The following camera sits 1.6 east, 1 north, and 2.8 above the actor's body center, turned 122 degrees left and pitched 56 degrees down, so it looks back at the diver from inside the shaft. `clear` fills the shaft with dirt.

`NetherSets` holds the sets of the Nether skill, for sheets with `"world": "minecraft:the_nether"`. They are built mostly from blackstone, polished blackstone, soul soil, basalt, and netherrack. The sets with fire or lava (`nether-soulfire`, `nether-fire`, `nether-brawl`, `nether-lava`, `nether-strider`) contain nothing flammable, so the flames have nothing to burn. `demo reset` removes them all.

- `nether-soul`: a soul soil path 5 blocks wide (x -2..+2) from z +1 to z -30 in the top layer, curbed with polished blackstone bricks, with basalt posts at its far end. Following camera of `runway`.
- `nether-soulfire` and `nether-fire`: soul fire on soul soil, or fire on netherrack, 2 blocks north of the actor (0 0 -2), in a 3 by 3 ring of polished blackstone in the top layer. Fixed camera at 6.5 2.4 0.5 facing west.
- `nether-lava`: a lava pool 5 blocks wide (x -2..+2) from z -1 to z -16 in the top layer, rimmed with blackstone, with basalt posts at the far corners. The actor starts on the rim. Following camera of `runway`.
- `nether-quarry`: a face 5 blocks wide and 2 high right north of the actor: blackstone at z -1, basalt at z -2, netherrack at z -3. Fixed camera at 6.5 2.4 0.5 facing west.
- `nether-magma`: a 3 by 3 pad of magma blocks (x -1..+1, z -3..-1) in a 5 by 5 ring of polished blackstone in the top layer, right north of the actor. Fixed camera at 5.5 2.6 2.5, yaw 128.7, pitch 14.
- `nether-brawl`: the `nether-fire` hearth with a piglin sparring mob at 2.5 0 -2.0, east of the fire. Fixed camera at 5.5 2.8 3.5, yaw 144, pitch 14.8.
- `nether-blast`: a TNT block 3 blocks north of the actor (0 0 -3) on an obsidian pad 15 by 15 (x -7..+7, z -10..+4). The pad reaches past the blast radius of TNT. Fixed camera at 9.5 3.0 0.5, yaw 99.5, pitch 12.4.
- `nether-barter`: three piglin sparring mobs at -1.0 0 -1.5, 0.5 0 -2.0, and 2.0 0 -1.5, each 2.5 blocks from the actor, on a floor of polished blackstone bricks with gilded blackstone corners. Fixed camera at 8.5 4.0 -0.5 facing west, pitched 20.6 degrees down.
- `nether-skull`: a polished blackstone brick wall 7 blocks wide and 5 high (x -3..+3) at z -14 between basalt posts. Fixed camera at 9.5 3.5 -6.5 facing west, pitched 12.5 degrees down.
- `nether-strider`: the `nether-lava` pool with a strider sparring mob on the lava at 0.5 0 -2.5, within reach of the actor on the rim. Fixed camera at 7.5 3.5 1.5, yaw 116.6, pitch 15.6.
- `nether-wither`: wither roses on soul soil (x +2..+4, z -1..+1) in a ring of polished blackstone, east of the actor, who starts facing east (yaw -90). Fixed camera at 6.5 2.8 5.5, yaw 140.7, pitch 12.7.
- `nether-harvest`: a wither skeleton sparring mob at 0.5 0 -2.0 on a nether brick floor (x -2..+2, z -4..-1) with nether brick fence posts at its far corners. Fixed camera at 5.5 2.8 2.5, yaw 125, pitch 16.4.
- `nether-feast`: a crimson nylium bed (x -4..-2) and a warped nylium bed (x +2..+4), both from z -4 to z -2, each with one fungus and three roots, leaving the view straight north open. Fixed camera at 1.5 2.6 -7.0, yaw 8.1, pitch 9.6, facing the actor.

`kinetics-spire` is a stone brick column 3 by 3 and 50 blocks tall, with the actor on top at 0.5 50 0.5 facing north. `clear` removes the whole column. The spire and the 20-block `kinetics-tower` share a following camera 6 east, 1 north, and 1.5 above the actor's body center, turned 99.5 degrees left and pitched 13.9 degrees down, so the column stays behind the falling actor.

A set can also place the opponent client by overriding `opponentStart()` in its `DemoSet` (a `SimpleSet` always uses the default). The default puts the opponent 3 blocks south of the actor start, at the same height, facing north (yaw 180), toward the actor.

All poses are relative to the set origin the site gives, except following camera poses. Camera poses give the eye position. Actor poses give the feet position.

### Following cameras

A following camera pose is an offset from the actor, written in world axes:

- `x`, `y`, `z`: the camera eye relative to the actor's body center, which is the feet position plus half the player's current height: 0.9 standing, 0.3 while swimming. East, up, and south are positive.
- `yaw`: added to the actor's body yaw. 0 looks the way the actor faces, negative turns the view left, positive turns it right.
- `pitch`: the view pitch. Positive looks down.

`demo set` reports such a camera unchanged, with `"follow": true` added, and the observer client follows the actor with it.

The position offset does not turn with the actor, while the view does. A following camera suits takes where the actor keeps its heading, such as the runway sprints.

`demo actor <player>` puts the actor in survival with an empty inventory, no effects, full health and food, a hidden name tag, and teleports it to the set's start pose. `demo actor <player> opponent` does the same for the opponent client's player and teleports it to the set's `opponentStart()` instead. It then removes every entity inside the set area (x -15..+15, z -60..+10 around the origin) except players and the set's tracked sparring mobs, sets vanilla XP to level 0 with an empty bar, refills the air supply, clears fire and arrows stuck in the body, and resends the inventory to the client. Animals outside the set area stay.

`demo park <player>` puts the player in spectator mode at the spawn of the server's main world, away from the set, and replies `ADAPT_QA DEMO PARK <player>`. An opponent stage parks the opponent after it joins and before every take that does not need it.

`demo give <player> <hotbar slot> <item> <count>` puts a Golemancy item (`crook`, `blank_core`, `core/<role>`, `blank_node`, `node/<type>`, `blank_rune`, `rune/<aspect>/<tier>`, `masterwork_heart`) into a hotbar slot, so an entry's `pre` does not hand-write its item data. `demo bind <player> <tag> <core>` binds the golem carrying the scoreboard tag `<tag>` to the player with the named core (`blank` or a role), the way the Animus ritual does, so an entry that is not about the ritual skips its minute of beats. `demo probe <player>` replies with the Golemancy nodes near the player (type, face, status, open tasks), the player's loaded golems, and the player's Golemancy adaptation levels, and logs the same line to the server log, which is how a take that does no work gets diagnosed. `demo set` first clears, for the studio's own players only (the studio actor and every `AQA`-prefixed player; no other player), the Golemancy roster (golems, lattice runes, servant channel) and the Golemancy adaptation preferences, and removes the nodes of those players inside the set area, which hands the node items back to their owners, and `demo actor` empties the inventory a moment later, so the runner polls `demo probe` after a `demo set` that reports `"cleared"` above 0 until the refunds are in the inventory and no golem is left.

`demo lumber scan <world> <x> <z> <radius>` loads the chunks around the column, runs the Lumber Core tree detector on every log, wood, and stem component in it, and logs one `ADAPT_QA LUMBER TREE` line per component with its blocks, footings, leaves and their persistence, touching blocks, building contacts, trunk columns, and the detector's verdict for each candidate base. `demo lumber dump <world> <x> <y> <z>` logs the component at that block layer by layer. `demo lumber node <player> <x> <y> <z> <radius>` places a Lumber Node for the player on top of that block and sets its work area radius. These commands probe how the detector judges generated trees, such as the trees of an Iris pack.

`demo sync <player>` resends the player's inventory to the client and replies `ADAPT_QA DEMO SYNC <player>`. Every take runs it after the `pre` commands, because a client can keep showing an empty hotbar while the server holds the item that `pre` gave.

## Sheets

`bukkit/src/test/demo/sheets/<skill>.json` maps every adaptation id of the skill in `bukkit/src/test/gameplay/adaptation-matrix.json` to an entry. The sheet must cover the matrix exactly. Scenario files use the same entry fields (see Scenario files).

| Field | Meaning |
|---|---|
| `world` | Top level of the sheet, beside the entries: `minecraft:overworld` (the default) or `minecraft:the_nether`. Every entry of the sheet plays on that world. |
| `set` | Set name. Required. |
| `level` | Adaptation level to claim. |
| `prerequisites` | Adaptations the claim requires, each `{"name": "<adaptation id>", "level": <level>}`, claimed in order before the entry's own claim. `set adaptation` refuses an adaptation until its required adaptations are learned. The skill comes from `adaptation-matrix.json`, so a prerequisite may belong to another skill. Validation reports a name outside the matrix, the entry's own id, and a level below 1. |
| `grants` | RCON commands run after the adaptations are cleared and before the claims. See Scenario files. |
| `claim` | `false` skips the claim of the entry's own adaptation. See Scenario files. |
| `assert` | Effect assertions read before and after the take. See Assertions. |
| `pre` | RCON commands run after the claim, before the settle. `{actor}` is replaced by the actor name and `{opponent}` by the opponent name. |
| `opponent` | `true` when the take needs the opponent client. Refused for now. See Opponent. |
| `plugins` | Additional server plugins required by this entry. Currently supports `["Gloss"]` for Insight. Missing packed jars stop preparation. |
| `prelude` | Beats run before recording, usually a `look` or `lookAt` to aim. |
| `beats` | Recorded beats. Required and non-empty. |
| `expect` | `{"sound": ..., "particle": ...}` with at least one of the two, or `{"visual": "<what must be seen>"}` alone. See Visual-only takes. |
| `maxTicks` | Recording budget for the beats, counted from the recording start. Default 400. |
| `camera` | Observer camera override `{"x", "y", "z", "yaw", "pitch"}` relative to the set origin, at eye height. With `"follow": true` the values are an offset from the actor, as for a following set (see Following cameras). |
| `skip` | Reason text. See Skips. |
| `allowClose` | Clip-second windows `{"from", "to", "reason"}` that excuse a bound golem inside 2.5 blocks of the actor, with the reasons `bind-ritual`, `frozen-gui` and `golem-errand`, each with a distance floor. See Take and clip checks. |

### Beats

Camera turns and cursor travel execute inside the client as single eased animations. The director waits for completion before the next action; an animation that remains active beyond four extra ticks fails the take.

| Verb | Fields | Behavior |
|---|---|---|
| `look` | `yaw`, `pitch`, optional `ticks` | Set the view angle, or ease toward it over 1-200 ticks using the shortest yaw turn. |
| `lookAt` | `offset: [x, y, z]`, optional `ticks` | Aim from the actor's eye at a point relative to the set origin; `ticks` eases the turn and waits before the next action. |
| `keys` | `hold`, `ticks` | Hold the keys for `ticks`, then release. |
| `press` | `hold`, `off`, `ticks` | Set `hold` keys down and `off` keys up with a lease of `ticks`, and continue immediately. |
| `tap` | `key`, `ticks` | Hold one key for `ticks` (default 2), then release. |
| `click` | `key` | Click `attack`, `use`, `swapHands`, `drop`, or `inventory` once. |
| `wait` | `ticks` | Wait client ticks. |
| `waitFor` | one of `sound`/`particle`, `near` `{target or point, within}`, `crosshair` (`entity`/`block`), `state` (`inWater`, `swimming`, `onGround`, `airborne`); `timeout` | Wait until the event arrives or the condition holds. `timeout` defaults to 100 ticks. On timeout the take fails; in a control take the timeout is recorded as absent. |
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
| `screenKey` | `key`, optional `action` (`tap`, `down`, `up`), `mods` (`shift`, `control`, `alt`, `super`) | Press a key on the open screen: `escape`, `enter`, `tab`, `space`, `left`, `right`, `up`, `down`, `backspace`, or one lowercase letter or digit. |
| `scroll` | `amount` | Scroll the open screen at the cursor. |
| `waitUi` | `screen`, or `widget`, `widgetPrefix` or `label`; optional `timeout` (default 100), `closed: true` | Wait until the Adapt UI probe shows the named screen and a matching widget, or with `closed` until the screen is gone. On timeout the take fails. |
| `approach` | `to` `[x, y, z]` or `target` (a moving entity), optional `stop` (blocks, default 1.5, 2.5 for a target), `sprint`, `face` (`[x, y, z]` or `false`), `carry` | Walk to within `stop` of a point or a moving entity, then turn to `face` (default `to`, or the target's body). `face: false` skips that turn. `carry: true` keeps the keys down 6 ticks past arrival so the next beat takes over without a stop. The take fails after `40 + 8 * distance` ticks. |
| `glance` | one of `at` `[x, y, z]`, `target`, or `yaw`/`pitch`; optional `hold` (ticks, default 8), `calm` | Turn to it, hold, and return to the previous aim. |
| `track` | `target` (`opponent`, `tag:<scoreboard tag>`, `projectile`, or `point` with `[x, y, z]`), `ticks`, optional `offset`, `lag`, `wait` | Follow it with the view for `ticks`. `projectile` is the nearest projectile in flight within 64 blocks. `wait: false` starts the pursuit and lets later beats run under it. |
| `spar` | `target`, optional `swings` (1 to 6, default 1), `range` `[near, far]` (default `[2, 3.2]`), `trigger` (the swing that sets the `trigger` mark, default the last), `timeout` (ticks, default 160), `gap` `[fewest, most]` (ticks between swings, default 13 to 19) | Fight a moving mob: turn onto it, keep the distance inside `range`, and swing when it is in reach under the crosshair. The take fails if the swings are not done within `timeout`. |
| `idle` | `ticks`, optional `drift` (degrees, up to 4) | Wait with a small view drift. |
| `watch` | `at` `[x, y, z]` or `target` as for `track`, `ticks` (4 to 45), optional `drift`, `aimError`, `calm` | Turn to the result after the `trigger` mark and hold on it. |

Keys: `forward`, `back`, `left`, `right`, `jump`, `sneak`, `sprint`, `attack`, `use`, `swapHands`, `drop`, `inventory`.

`swapHands` is the swap item with off hand key (F by default): it swaps the selected hotbar item with the off-hand item. `drop` is the drop item key (Q by default): it throws one item of the selected stack. The game acts on these two once per key press, not while the key is held, so `click`, `tap`, `keys`, and `press` each act once when the key goes down, and holding it longer or sending it again while it is still held does nothing more. To act again, release the key first (`keys` and `tap` release it at their end, `press` when its lease runs out), or use another `click`.

Any beat of `look`, `lookAt`, `keys`, `press`, `tap`, `click`, `slot`, `window`, and `anvilName` may add `"actor": "opponent"` to drive the opponent client instead of the actor. `lookAt` then aims from the opponent's eye. `keys` and `tap` still count their ticks on the actor's client, which is the recording clock, and `wait`, `waitFor`, `command`, and `hit` always belong to the actor.

Validation rules:

- `keys` and `press` need a non-empty `hold`.
- `ticks` on `keys`, `press`, and `tap` is an integer from 1 to 200.
- `off` is only allowed on `press`.
- `tap` keys must be in the key list. `click` takes `attack`, `use`, `swapHands`, `drop`, or `inventory`.
- `waitFor` needs exactly one of a sound or particle, `near`, `crosshair` or `state`. Its `timeout` is an integer of at least 1.
- `slot` needs an `index`, an integer from 0 to 8.
- `window` needs an `action`: `list`, `click`, `shift`, `drop`, or `close`. `click`, `shift`, and `drop` need a `slot`, an integer of at least 0, and take an optional `button` of 0 or 1. `list` and `close` take neither.
- `anvilName` needs a `text` of 1 to 50 characters.
- `actor`, when present, must be `opponent`, only on the verbs listed above, and only in an entry with `"opponent": true`. `{opponent}` in `pre` or in a `command` beat also needs `"opponent": true`.

The beats `mark`, `keybind`, `chat`, `point`, `mouse`, `hold`, `screenKey`, `scroll`, and `waitUi` act on the actor's client and are only checked for a known verb at validation time. The cursor of `point`, `mouse` and `scroll` is the bridge's own drawn cursor, so it works on any screen, not only container screens, and the desktop mouse is never touched. `cursor` operations on a container screen still check the container id.

### Opponent

An entry with `"opponent": true` (and its beats with `"actor": "opponent"` or `{opponent}` in a command) records only on a stage started with an opponent client (`run --opponents <n>`); other stages leave the job for one that has it. The opponent is Psycho_Magic. Each take sends `demo actor <opponent> opponent` when the entry needs the opponent and `demo park <opponent>` otherwise. Sparring mobs remain the default for effects that need a second target.

`agility-kip-up` is the reference entry: the opponent aims at the actor in the prelude, walks up with `press forward`, hits with `click attack`, and the actor jumps right after the hit.

### Containers

`window` and `anvilName` act on the screen the client has open, so the take opens it first: aim at the block (crafting table, anvil, chest), `click` `use`, and `wait` 5 ticks before the first `window` beat. The bridge rejects a `window` beat when no container screen is open, and an `anvilName` beat when no anvil screen is open or the anvil's first slot is empty. A rejection fails the take, so `{"verb": "window", "action": "list"}` also checks that the container opened.

Slot clicks, shift-clicks, and drops move a visible cursor to the slot over 2-6 ticks according to distance, pause for one tick, then act and allow two ticks for the result. Budget up to nine extra ticks per slot action in `maxTicks`. Cursor movement uses GUI coordinates and leaves the desktop mouse alone. Hover highlights, tooltips, and carried items use the same cursor, which is drawn into live POV captures. The bridge rejects cursor and slot actions when the expected container ID has changed.

`window` with `action: hover` moves to `slot` without clicking and holds for 12 ticks so its tooltip can be read (allow up to 18 ticks total). `action: button` uses `index` for an available enchanting offer (0-2) or visible stonecutter recipe, moves to its button, then invokes the actual screen click (allow up to nine ticks). Bridge state lists available button centers under `container.controls`; an unavailable control fails before input.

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

## Hidden client input

Authorized held attack input follows vanilla block-breaking logic even when the studio client has not captured the desktop mouse. The bridge bypasses only the mouse-grab condition for an active attack lease; GUI, item-use, target, and survival checks still apply. Synthetic interactions count as client activity to prevent idle throttling. Bridge state exposes `mouseGrabbed` and `bridgeAttackActive` for verification. The desktop cursor remains under user control.

## Evidence

- A name without a namespace means `minecraft:`, so `cloud` matches `minecraft:cloud`. Names must match exactly after that.
- Sounds count when the client plays them between the start and stop ticks.
- Particles count only when the client rendered them. The particle must appear in the pov view.
- The receipt detail reads `sound=<found> particle=<found>`. An expectation that is not set reads `n/a`.

## Visual-only takes

An adaptation that plays no sound and spawns no particle, but whose effect is visible on screen (movement, blocks, entities), gets `expect.visual`, a text naming what the clips must show:

```json
"expect": {"visual": "The actor is launched forward and lands 8 blocks ahead."}
```

- `visual` must be a non-empty string and cannot be combined with `sound` or `particle`.
- The take passes the evidence check without any event. A timed-out beat or a take error still fails it.
- The receipt keeps the text in `visual`, the evidence detail reads `visual-only: <text>`, and the console prints it on the `[TAKE]` line.
- Nothing checks the clip automatically. Whoever runs the batch confirms from frames of both clips that the text is true, and reshoots the id or turns the entry into a skip when it is not.

An adaptation with a sound or a particle uses `sound` or `particle`, even when its effect is also visible. An adaptation with nothing visible gets a skip.

## Skips

Use a skip entry with only a reason when no visible proof can be recorded. Passive effects can instead use a controlled comparison: Marathoner records two matched sprints with the real hunger HUD, and Polymath records equal sword hits with measured skill XP. Their fixture prepares matched starting state before each pass and labels the measured sidebar as `Demo comparison`.

A skip entry needs no `set`, `beats`, or `expect`, and cannot carry beats. It is never queued; `not queued` names the reason.

## Take and clip checks

Three checks keep a golem from filling the camera's view and keep a broken or oversized clip from reaching the library.

**Golem proximity.** While a take records, the runner sends `adaptqa demo near <actor>` every 5 ticks (`SAMPLE_TICKS`), from the recording start through the closing settle, so the first half second of the clip is sampled too. The fixture answers `ADAPT_QA DEMO NEAR nearest=<blocks>` with the distance from the actor to the nearest bound golem of the actor (two decimals, `none` when no golem is loaded); `demo probe` carries the same `nearest=` field in its header. `ProbeFormat.java` is the one source of both formats, and `test_proximity.py` reads it to prove the studio's patterns match. Samples are dated in clip seconds (`(tick - start tick - START_TICK) / 20`), and samples before the clip starts are ignored.

- The closest sample is stored in the receipt as `min_golem_distance` with its clip second as `min_golem_time` (both null when the take has no golem; the earliest sample wins a tie) and printed on the take's console line as `min_golem_distance=2.50 at 12.5s`.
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
