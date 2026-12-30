# InControl for Fabric 1.21.1

Fabric port of InControl 10.5.1. Controls mob spawning and despawning, loot, experience, player effects, block and entity interactions, phases, areas, and custom world events using the existing InControl JSON rules and commands.

Requires Minecraft **1.21.1**, **Java 21**, **Fabric Loader 0.16.14 or newer**, and **Fabric API 0.116.6+1.21.1 or newer for 1.21.1**.

Install the built mod jar and Fabric API in `mods/`. Rules remain in `config/incontrol/` with the same filenames and syntax. Server settings remain in `<world>/serverconfig/incontrol-server.toml`. New worlds use the defaults from `defaultconfigs/incontrol-server.toml`. `/incontrol reload` reloads both rules and server settings. Inventory conditions use the Fabric Transfer API. Use Fabric's `c:` convention tags in rules that previously referenced Forge tags.

Team Reborn Energy is optional. If another mod provides it, `energy` conditions read the energy stored in items and blocks. Without it, these conditions read zero, just as they do for items and blocks without energy storage.

[InControl documentation](https://mcjty.eu/docs/mods/control-mods)

Spawn rules with `"when": "onjoin"` support the optional `"firstjoin"` condition. Set it to `true` to apply a rule only when a mob first joins the world, or `false` for subsequent joins. Omitting it matches every join as before. First-join tracking persists across chunk/world reloads and dimension transfers; existing mobs loaded from disk do not count as new mobs. Using `firstjoin` with another `when` value is rejected.

## Messages, sounds and particles on Fabric 1.21.1

In `config/incontrol/events.json`, this rule counts zombie kills across
the save. Only the killer sees the new total and hears the chime.
Everyone nearby can see the particles where the zombie died.

```json
[
  {
    "on": "mob_killed",
    "parameters": {"mob": "minecraft:zombie", "player": true},
    "number": {"name": "zombies", "value": "+1"},
    "message": {"text": "Zombies defeated: {number:zombies}", "actionbar": true},
    "sound": {"id": "minecraft:entity.experience_orb.pickup", "to": "actor", "pitch": 1.25},
    "particle": {"id": "minecraft:happy_villager", "count": 12, "spread": 0.4, "offset": [0, 0.5, 0]}
  }
]
```

Each rule can use each action once. The order is `spawn`, `phase`,
`number`, `message`, `sound`, `particle`, then `command`, regardless of
the order of JSON fields.

### Choosing who receives an action

All three actions accept `to` in their object form.

| `to` | Who receives it |
|---|---|
| `actor` | The player who broke the block, killed the mob or crossed the boundary |
| `area:crypt` | Players currently inside the named In Control area in its dimension |
| `dimension` | Players in the event dimension |
| `all` | All online players, including players in other dimensions |

A plain `"message": "Welcome!"` sends private chat to the actor.
Without a player, `to: actor` does nothing. This includes `custom`,
`day_started`, `phase_changed`, a disconnect and a kill by a mob.
Choose an audience explicitly for those events. For example, announce
dawn to everyone and play a bell only for occupants of the `crypt` area
defined below.

```json
[
  {
    "on": "day_started",
    "message": {"to": "all", "text": "Day {day} has begun."},
    "sound": {"to": "area:crypt", "id": "minecraft:block.bell.use", "source": "block"}
  }
]
```

Use `actionbar: true` to show the message above the hotbar. Literal text
and translation arguments accept `{actor}` (empty if absent), `{day}` and
`{number:name}` (zero if unset). For client-side translation, use
`"message": {"translate": "pack.bounty", "with": ["{actor}", "{number:remaining}"]}`
and supply a language entry such as `"pack.bounty": "%1$s has %2$s kills left"`
in the resource pack.

### Choosing where sounds and particles play

Without `to`, `"sound": "minecraft:block.bell.use"` and
`"particle": "minecraft:flame"` play at the event block for nearby players.
With `to`, each recipient gets the effect at their own position by default.
Override the location with `at` independently of the audience.

- `origin` uses the event block center. Global day and phase events use
  Overworld spawn. For example, `"particle": {"id": "minecraft:flame", "to": "actor", "at": "origin"}`
  makes the particles at the original block visible only to the actor.
- `actor` uses the causing entity's current position and skips the effect
  if there is no actor.
- `recipient` requires `to` and uses each recipient's feet.

Positional effects respect normal Minecraft distance and dimension limits.
Use a registered sound ID. `volume` and `pitch` default to 1. `source`
uses the sound categories from `/playsound` and defaults to `master`.
Particle IDs accept `/particle` options such as `"minecraft:dust{color:[1.0,0.0,0.0],scale:1.0}"`.
`count` defaults to 1 and accepts 1 through 4096. `offset` moves the center
by `[x, y, z]` blocks. `spread` accepts one value or three axis values.
Offset, spread and `speed` default to zero.

## Upgrading packs that use daycount on Fabric 1.21.1

Starting with 1.21.1-10.5.0-fabric, check `conditions.daycount` in `phases.json`
and `daycount` in `spawn.json`. Earlier 1.21.1
versions reported an unknown expression for an integer and ignored that
condition. The other conditions still applied.

- Keep `"daycount": 7` to match days 0, 7, 14 and so on. Add
  `"mindaycount": 1` to exclude day 0. Use `"daycount": "eq(7)"` for
  day 7 alone. Existing expressions such as `"repeat(7,0,0)"` still work.
- If you relied on the interval being ignored, remove just `daycount`.
  Otherwise a phase may turn off between matching days, or a spawn
  rule may stop matching and let a later rule take effect.
- Use a positive integer without quotes. A quoted number like `"7"`
  is still an invalid expression. Zero, negative, fractional and
  out-of-range intervals are reported and ignored.

## Setting counters on Fabric 1.21.1

Starting with In Control 1.21.1-10.5.0-fabric, a leading integer sets the counter.
An initial operator changes its current value. Operations run from left
to right in both `number` and `changenumber`.

| Goal | In `events.json` | In a rule such as `spawn.json` |
|---|---|---|
| Reset to zero | `"number": {"name": "kills", "value": "0"}` | `"changenumber": "kills=0"` |
| Set to ten | `"number": {"name": "kills", "value": "10"}` | `"changenumber": "kills=10"` |
| Add ten | `"number": {"name": "kills", "value": "+10"}` | `"changenumber": "kills=+10"` |

Earlier builds skipped the first digit of an assignment. Check any
expressions starting with a digit when upgrading. For example, `"123"`
used to set 23 and now sets 123. A single digit used to be rejected.
Both `"010"` and `"*0+10"` still set ten. To support older builds too,
use `"*0+10"` to set ten and `"*0"` to reset to zero.

## Starting a new day on Fabric 1.21.1

Use `day_started` in `config/incontrol/events.json` to run actions once
per save each time In Control counts a new day. This example refills
the bounty pool to ten each morning and announces every seventh day.

```json
[
  {
    "on": "day_started",
    "number": {"name": "bounties", "value": "10"}
  },
  {
    "on": "day_started",
    "parameters": {"daycount": 7},
    "command": ["say The weekly market is open!"]
  }
]
```

- Omit `parameters` for every dawn. A positive integer `daycount` matches
  multiples of that number, so `7` matches days 7, 14, 21 and so on.
  Use `"daycount": "eq(7)"` for day 7 alone. The optional `mindaycount`
  includes its lower bound and `maxdaycount` excludes its upper bound.
- In Control counts a transition from night to day in the Overworld,
  including sleep and `/time set day` at night. A new world starts at
  day 0 without an event. Reloading rules, setting `/incontrol days`
  directly or jumping from daytime to daytime does not trigger it.
- Automatic phases update before these rules run. Rules run in file
  order using the day number at dawn. Spawns and relative commands use
  the Overworld spawn point. There is no player for `@s`.

## Entering and leaving areas on Fabric 1.21.1

Use the name of an existing In Control area in `parameters.area`.
For example, define a crypt in `config/incontrol/areas.json`.

```json
[
  {
    "name": "crypt", "dimension": "minecraft:overworld", "type": "box",
    "x": 100, "y": 40, "z": 200, "dimx": 12, "dimy": 5, "dimz": 12
  }
]
```

In `config/incontrol/events.json`, start the encounter when the first
player arrives, welcome each visitor and end it when the last player leaves.

```json
[
  {
    "on": "area_entered",
    "parameters": {"area": "crypt", "first": true},
    "phase": {"names": "crypt_active"},
    "number": {"name": "crypt_visits", "value": "+1"}
  },
  {
    "on": "area_entered",
    "parameters": {"area": "crypt"},
    "message": "You hear footsteps in the crypt."
  },
  {
    "on": "area_left",
    "parameters": {"area": "crypt", "last": true},
    "phase": {"names": "crypt_active", "set": false}
  }
]
```

- Omit `first` or `last` to match every arrival or departure. Use
  `"first": false` for arrivals while someone else is inside, or
  `"last": false` for departures that leave someone inside.
- `playersbefore` and `playersafter` optionally match exact player counts.
  For instance, `{"area":"crypt","playersafter":3}` on `area_entered`
  matches the third arrival. All matching rules for a crossing run in file order.
- Spawns, relative commands and dimension checks use the first block
  inside for entry and the last block inside for exit. `@s` is the player
  who crossed. Logging in inside counts as an arrival. Disconnecting
  inside counts as a departure with no player available for `@s`.
- In Control checks the block at each online player's feet at the end of
  each server tick. Teleports and dimension changes count. A visit entirely
  between two checks is invisible. Overlapping areas work independently.
  The first check after loading or reloading records occupants silently.
- When players swap places in a tick, arrivals count toward occupancy
  before departures so the room stays occupied. Exit actions run before
  entry actions, including when moving between dimensions.

### Previewing an area

After `/incontrol reload`, stand near the crypt in the Overworld and run
`/incontrol viewarea crypt`. Only you see the cyan particles. They trace
the outer edges of the included blocks and the boundary at your feet.
For cylinders and spheres the outline follows the same block rounding
as the rules, so it can have corners.

| Command | Effect |
| --- | --- |
| `/incontrol viewarea crypt` | Preview the area for 30 seconds. |
| `/incontrol viewarea crypt 90` | Preview it for 90 seconds. |
| `/incontrol viewarea off` | Stop sending particles. Existing ones fade away. |

Use Tab to complete names from `areas.json`. Quote names with spaces.
To preview an area named `off`, use `/incontrol viewarea "off"`.
Like `/incontrol area`, this requires permission level 2. You can also
use `/ctrl viewarea`. No client mod is required.

Only lines within 64 blocks of you appear. Move towards the boundary if
you're deep inside a large area. Starting another preview replaces yours.
Changing dimensions, disconnecting or reloading In Control rules ends it.

## Phase changes for Fabric 1.21.1

Use `phase_changed` in `config/incontrol/events.json` to run actions when
a named phase starts or ends. This example counts sieges and announces
both the start and the end.

```json
[
  {
    "on": "phase_changed",
    "parameters": {"phase": "siege", "active": true},
    "number": {"name": "sieges", "value": "+1"},
    "command": ["say The siege has begun!"]
  },
  {
    "on": "phase_changed",
    "parameters": {"phase": "siege", "active": false},
    "command": ["say The siege is over."]
  }
]
```

Set `parameters.phase` to one phase name. Use `active: true` for the
start, `active: false` for the end, or omit `active` to match both.
This works with commands, rule actions (including toggles) and automatic
changes from `phases.json`. Setting an already active phase or clearing
an inactive one does nothing. Loading a save and the first automatic
phase check establish the starting state silently.

Changes run in order at the start of the Overworld tick, after automatic
phase checks. Each change runs once for the whole save. `active` matches
the recorded change even if the phase changed again before delivery.
Regular `conditions` check the current state when the rule runs. For
example, a rule that requires `"conditions": {"phase": "siege"}` will
usually skip the end of a siege.

All event actions are available. Choose an audience for messages.
Spawns and commands use the Overworld spawn point. There is no source
entity for `@s`. For a player-relative command, use a selector such as
`execute as @a at @s run ...`. Changes caused by these actions join
the end of the queue. To stop loops, In Control allows up to 256 extra
changes during one pass, then reports an error and drops the remaining
notifications. Reloading the rules also discards pending changes.

To try the example, leave `siege` out of `phases.json`, run
`/incontrol reload`, then run `/incontrol setphase siege` twice and
`/incontrol clearphase siege` once. You should see two announcements
and the `sieges` count in `/incontrol numbers` should increase by one.

## Click rules for Fabric 1.21.1

Put a JSON array in `config/incontrol/leftclicks.json` or
`config/incontrol/rightclicks.json`. The first matching rule runs.
Existing rules, including those without a `block` filter, still apply only
to blocks. Use `entity` in place of `block` for an entity type ID, a
`#namespace:tag` or a list of either.

### Repair an entity in two steps

This working `rightclicks.json` example takes two copper ingots, then one
redstone dust, to restore an iron golem to full health. Another player can
finish a repair that someone else started. Each golem remembers its own
progress across saves. Neither step charges twice.

```json
[
  {
    "entity": "minecraft:iron_golem",
    "helditem": "minecraft:copper_ingot",
    "notentitydata": {"frame": true},
    "consume": 2,
    "setentitydata": {"frame": true},
    "result": "deny"
  },
  {
    "entity": "minecraft:iron_golem",
    "helditem": "minecraft:redstone",
    "entitydata": {"frame": true},
    "notentitydata": {"repaired": true},
    "consume": 1,
    "nbt": {"Health": 100},
    "setentitydata": {"repaired": true},
    "result": "deny"
  }
]
```

For a modded target, substitute its entity type, materials and actual repair
field. Inspect the target with `/data get entity` before choosing the field.
For example, a vehicle might store damage in a different tag. The target
must accept the player's crosshair as an entity hit. Ordinary loose item
stacks on the ground do not receive these clicks.

- `setentitydata` merges your own fields into the target's
  persistent `incontrol:click_data` attachment. A mod does not need to understand these fields.
  `entitydata` requires all the listed fields to match. `notentitydata`
  excludes that match, so it also works on a fresh target without the field.
  You can reset flags by setting them to false.
- `matchnbt` checks a partial compound against the target's saved NBT.
  `nbt` merges a compound into the entity or block entity as with
  `/data merge`. Other fields are preserved. Lists are replaced as a whole.
  Use a JSON object or a quoted SNBT compound for exact numeric types.
  Player NBT cannot be edited.
- `"attributes": {"minecraft:generic.max_health": 40}` sets base values
  on a living target. Registered mod attributes work too. The target must
  have every specified attribute. Attributes apply before `nbt`, so the
  same rule can also set `Health` to the new maximum.

### Hands, consumption and cancellation

- Use `"helditem": {"empty": true}` for an empty hand, `{"empty": false}`
  for any non-empty hand, or a specific item ID. Omitting `helditem` accepts
  either. Left clicks use the main hand. Right clicks default to the main
  hand. Set `"hand": "off"` for the off-hand attempt if Minecraft reaches it.
  `helditem`, `lackhelditem`, `consume`, `sethelditem` and `setheldamount`
  use that hand. `playerhelditem` and `offhanditem` always check the main
  hand and off hand respectively.
- `consume` defaults to `false`. Use `true` for one item. A positive integer
  takes that many, including in creative mode. If the stack is too small
  the rule does not match. Existing `setheldamount` rules still work.
- `"result": "deny"` runs the actions and cancels mining, attacking or
  normal use. Omit `result` or use `"default"` to let the normal action
  proceed. `"allow"` also lets entity interactions proceed and retains
  the existing allow behavior for blocks. Messages and inventory actions refer
  to the clicking player. Entity actions refer to the target.

### Replace or edit a block

Use either click file. The first rule removes dirt with an empty hand and
drops its normal loot. The second takes a stick and replaces sand without
dropping sand. The third edits a barrel in place, keeping its inventory.

```json
[
  {
    "block": "minecraft:dirt",
    "helditem": {"empty": true},
    "setblock": "minecraft:air",
    "dropblock": true,
    "result": "deny"
  },
  {
    "block": "minecraft:sand",
    "helditem": "minecraft:stick",
    "consume": true,
    "setblock": "minecraft:glass",
    "result": "deny"
  },
  {
    "block": "minecraft:barrel",
    "helditem": {"empty": true},
    "nbt": {"Lock": "Workshop"},
    "result": "deny"
  }
]
```

`dropblock` requires `setblock`. It uses the original block's loot table,
block entity and held tool when the block type changes. The loot table may
yield nothing. The existing `drop` action still drops explicitly named items.
When combined with `setblock`, `nbt` edits the replacement block entity.
For saved block entity components, use the `components` compound inside
`nbt`, for example `{"nbt":{"components":{"minecraft:custom_data":{"serviced":true}}}}`.
For block state properties, use the existing object form, for example
`"setblock": {"block":"minecraft:oak_log","properties":[{"name":"axis","value":"x"}]}`.

## Debug a mob that spawned unexpectedly

1. Run `/incontrol debug` **before** reproducing the spawn. The server records
   the `spawn.json` checks for every mob while debug mode is on.
2. Look at the mob from within 32 blocks and press **I** or run
   `/incontrol debug mob`. With In Control installed on the client, you can
   rebind **Debug mob spawn** under **Controls → Key Binds → In Control**.
   You can also select one entity with a command such as
   `/incontrol debug mob @e[type=minecraft:zombie,sort=nearest,limit=1]`.
   Inspection requires permission level 2. Scroll up in chat to read longer reports.
3. Run `/incontrol debug` again to stop recording and free the history.
   Reloading In Control rules and stopping the server also clear the history.

The first line shows the mob ID, coordinates and spawn type from the
earliest recorded spawn stage. Each stage lists its rules underneath.
A later rejoin has its own label and leaves the original header intact.

The report and server log count entries in `spawn.json` from **#1**.
If the third entry is the first active `onjoin` rule, it still appears
as **#3** in the report and `Join Rule 3` in the log.
`/incontrol showstats` counts from **#1** separately in each file.
The Spawner section keeps the original `spawner.json` numbers across
dimensions. A rule that runs in several dimensions has one combined count.

Each stage shows the first failed condition for each rule it evaluated.
For example, `#2 failed minheight=80 (actual 64)` means rule #2 required a
height of at least 80 and the mob was at Y=64 when the rule ran. A match
shows its result and whether evaluation continued. The report lists only
rules that ran, so inactive phases and stopping matches can leave gaps
in the numbering.

Some spawns never run the default `position` stage. If you see
`position - no event recorded` followed by `finalize` or `onjoin`, check
the rule's `when` setting. A stage with no matches leaves the event
unchanged. A matched rule with result `DEFAULT` can still perform actions.

Inspecting a mob reads its saved results, including the original random
roll on a failed chance check. It cannot reconstruct an earlier spawn.
The server keeps these reports in memory during the debug session, so
turn debugging off when you finish. The usual match messages still go
to the server log.

## Debug a mob that was denied

Enable `/incontrol debug` before the spawn attempt. You can then inspect
denials without targeting a mob. Both commands require permission level 2.

- `/incontrol debug lastfail minecraft:zombie` shows the latest zombie
  spawn blocked by `spawn.json`.
- `/incontrol debug lastfail minecraft:zombie 3` shows the latest zombie
  spawn blocked by rule #3, even if another rule blocked a later attempt.

The report ends at the stage that blocked the attempt, for example
`finalize - denied by #3`. With `continue`, the last matching `position`
rule decides the outcome. At `finalize` and `onjoin`, the first denial
remains in effect. A failed condition alone does not block a spawn.
Vanilla spawn checks and cancellations by other mods are outside this report.

The server keeps only the latest denial for each mob type and denying rule
across all dimensions. The unfiltered command reads the newest of those
reports. Turning off debug mode, reloading the rules or stopping the server
clears them.

## Build

The project's `gradle/gradle-daemon-jvm.properties` requests Java 21 for Gradle itself. The wrapper selects a matching installed JDK, or downloads one using the configured URLs when needed, even if your shell uses Java 17:

```sh
./gradlew build
```

Keep that file in separate checkouts. The compilation toolchain alone does not select the JVM running Loom. For an older checkout without the daemon settings, point `JAVA_HOME` at a Java 21 JDK before building:

```sh
JAVA_HOME=/path/to/jdk-21 ./gradlew build
```

The installable jar is `build/libs/incontrol-1.21.1-10.5.1-fabric.jar`. The `-sources.jar` is for development.

## Publishing

The build uses a local `gradletools.gradle`, adapted from MultiWorkspace's `1.21_neo` helpers for Fabric. Release settings (`version`, `curse_type`, `projectId`, `projectSlug`, `modrinthId`, and `github_project`) are in `gradle.properties`. The `modpublisher(...)` helper configures ModPublisher to upload the remapped Fabric jar for Minecraft 1.21.1, with Fabric API as a required dependency and the existing optional dependency declarations.

Provide `curseforge_key` and `modrinth_token` in your user Gradle properties, or set `CURSEFORGE_TOKEN` (also accepts `CURSE_TOKEN`) and `MODRINTH_TOKEN`. Run `./gradlew publishMod` for both configured platforms, or `./gradlew publishCurseforge` / `./gradlew publishModrinth` individually. Platforms without credentials are skipped.

The changelog uses the first section of `changelog.txt`, including GitHub issue links. Set `CHANGELOG` to override it (`none` uses the file). Add `-PpublishDebug=true` to preview the publishing payload without uploading; the plugin still makes read requests to resolve platform metadata.

## IntelliJ IDEA

Use Java 21 for both the project SDK and Gradle JVM, then reload the Gradle project. Loom generates the **Fabric Client** and **Fabric Server** application configurations, which support IntelliJ debugging. To generate them explicitly, run `./gradlew ideaSyncTask`.

Select **Fabric Client** or **Fabric Server** in the run selector. Remove any old `InControl1.21_fabric: Client` / `Server` configurations left from NeoForge. A configuration referencing `ideBeforeRun` or `cpw.mods.bootstraplauncher.BootstrapLauncher` belongs to the old NeoForge setup and must be replaced with a Fabric configuration.

## Optional integrations

Serene Seasons, Lost Cities, CustomNPCs, and KubeJS have optional API adapters, activated only when their mod IDs are present. They require compatible **Fabric** versions of those mods exposing the corresponding APIs. These integrations have not been tested with external mods. NeoForge mod jars cannot be used on Fabric. The Game Stages, Baubles, and Enigma integrations remain the placeholders present in the original source; they do not provide working integrations.

Spawn finalization hooks cover vanilla mobs, including subclass overrides, and apply actions once through each inheritance chain. Modded mobs calling a vanilla superclass finalizer receive the hook there; mods that bypass all vanilla finalizers require their own integration. Placement rules cover player block-item placement, including rejected placement rollback. Interactions or spawning implemented entirely through another mod's custom code may require additional hooks.
