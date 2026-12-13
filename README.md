# InControl for Fabric 1.21.1

Fabric port of InControl 10.3.2. Controls mob spawning and despawning, loot, experience, player effects, block interactions, phases, areas, and custom world events using the existing InControl JSON rules and commands.

Requires Minecraft **1.21.1**, **Java 21**, **Fabric Loader 0.16.14 or newer**, and **Fabric API 0.116.6+1.21.1 or newer for 1.21.1**. Team Reborn Energy 4.1.0 is included in the mod jar for energy conditions.

Install the built mod jar and Fabric API in `mods/`. Rules remain in `config/incontrol/` with the same filenames and syntax. Server settings remain in `<world>/serverconfig/incontrol-server.toml`; `defaultconfigs/incontrol-server.toml` supplies defaults for new worlds. `/incontrol reload` reloads both rules and server settings. Fabric inventory and energy conditions use Fabric Transfer API and Team Reborn Energy providers. Use Fabric's `c:` convention tags in rules that previously referenced Forge tags.

[InControl documentation](https://mcjty.eu/docs/mods/control-mods)

Spawn rules with `"when": "onjoin"` support the optional `"firstjoin"` condition. Set it to `true` to apply a rule only when a mob first joins the world, or `false` for subsequent joins. Omitting it matches every join as before. First-join tracking persists across chunk/world reloads and dimension transfers; existing mobs loaded from disk do not count as new mobs. Using `firstjoin` with another `when` value is rejected.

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

The installable jar is `build/libs/incontrol-1.21.1-10.3.2-fabric.jar`; the `-sources.jar` is for development.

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
