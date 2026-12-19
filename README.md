# InControl for Fabric 26.2

Fabric port of InControl 11.1.0. Controls mob spawning and despawning, loot, experience, player effects, block and entity interactions, phases, areas, and custom world events using the existing InControl JSON rules and commands.

Requires Minecraft **26.2**, **Java 25**, **Fabric Loader 0.19.3 or newer**, and **Fabric API 0.155.2+26.2 or newer for 26.2**. Team Reborn Energy 5.0.0 is included in the mod jar for energy conditions.

Install the built mod jar and Fabric API in `mods/`. Rules remain in `config/incontrol/` with the same filenames and syntax. Server settings remain in `<world>/serverconfig/incontrol-server.toml`; `defaultconfigs/incontrol-server.toml` supplies defaults for new worlds. `/incontrol reload` reloads both rules and server settings. Fabric inventory and energy conditions use Fabric Transfer API and Team Reborn Energy providers. Use Fabric's `c:` convention tags in rules that previously referenced Forge tags.

[InControl documentation](https://mcjty.eu/docs/mods/control-mods)

## Click rules for Fabric 26.2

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
- `"attributes": {"minecraft:max_health": 40}` sets base values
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
    "nbt": {"CustomName": "Workshop"},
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

Run with a Java 25 JDK:

```sh
./gradlew build
```

The installable jar is `build/libs/incontrol-26.2-11.1.0-fabric.jar`; the `-sources.jar` is for development.

Minecraft 26.2 uses unobfuscated names, so the installable artifact is produced by `jar`; no remapping task is needed. Gradle 9.5.1 and Loom 1.17.17 are configured in this project.

Existing world phases, numbers, and day counters migrate from `data/InControlData.dat` to `data/incontrol/data.dat` on first load.

## Publishing

The build applies [MultiWorkSpace's shared Fabric 26.2 script](https://github.com/McJtyMods/MultiWorkSpace/blob/26.2_fabric/gradletools.gradle) from the workspace root or parent directory when available. Standalone checkouts can fall back to the remote branch. Release settings (`version`, `curse_type`, `projectId`, `projectSlug`, `modrinthId`, and `github_project`) are in `gradle.properties`. The `modpublisher(...)` helper configures ModPublisher to upload the Fabric jar for Minecraft 26.2, with Fabric API as a required dependency and the existing optional dependency declarations.

Provide `curseforge_key` and `modrinth_token` in your user Gradle properties, or set `CURSEFORGE_TOKEN` (also accepts `CURSE_TOKEN`) and `MODRINTH_TOKEN`. Run `./gradlew publishMod` for both configured platforms, or `./gradlew publishCurseforge` / `./gradlew publishModrinth` individually. Platforms without credentials are skipped.

The changelog uses the first section of `changelog.txt`, including GitHub issue links. Set `CHANGELOG` to override it (`none` uses the file). Add `-PpublishDebug=true` to preview the publishing payload without uploading; the plugin still makes read requests to resolve platform metadata.

## IntelliJ IDEA

Use Java 25 for both the project SDK and Gradle JVM, then reload the Gradle project. Loom generates the **Fabric Client** and **Fabric Server** application configurations, which support IntelliJ debugging. To generate them explicitly, run `./gradlew ideaSyncTask`.

Select **Fabric Client** or **Fabric Server** in the run selector. Remove any old `InControl1.21_fabric: Client` / `Server` configurations left from NeoForge. A configuration referencing `ideBeforeRun` or `cpw.mods.bootstraplauncher.BootstrapLauncher` belongs to the old NeoForge setup and must be replaced with a Fabric configuration.

## Optional integrations

Serene Seasons, Lost Cities, CustomNPCs, and KubeJS have optional API adapters, activated only when their mod IDs are present. They require compatible **Fabric** versions of those mods exposing the corresponding APIs. These integrations have not been tested with external mods. NeoForge mod jars cannot be used on Fabric. The Game Stages, Baubles, and Enigma integrations remain the placeholders present in the original source; they do not provide working integrations.

Spawn finalization hooks cover vanilla mobs, including subclass overrides, and apply actions once through each inheritance chain. Modded mobs calling a vanilla superclass finalizer receive the hook there; mods that bypass all vanilla finalizers require their own integration. Placement rules cover player block-item placement, including rejected placement rollback. Interactions or spawning implemented entirely through another mod's custom code may require additional hooks.
